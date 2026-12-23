package com.niva.backend.receptionist.application;

import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.niva.backend.audit.StaffNames;
import com.niva.backend.hospital.HospitalDirectory;
import com.niva.backend.hospital.HospitalInfo;
import com.niva.backend.identity.StaffDirectory;
import com.niva.backend.identity.StaffMember;
import com.niva.backend.receptionist.domain.CareCase;
import com.niva.backend.receptionist.domain.CareCase.CareCaseConflict;
import com.niva.backend.receptionist.domain.CareCaseEvent;
import com.niva.backend.receptionist.domain.CareCaseEventRepository;
import com.niva.backend.receptionist.domain.CareCaseRepository;
import com.niva.backend.receptionist.domain.CareDuty;
import com.niva.backend.receptionist.domain.CareDutyRepository;
import com.niva.backend.receptionist.domain.CareOutcome;
import com.niva.backend.receptionist.domain.ReceptionistSession;
import com.niva.backend.receptionist.domain.ReceptionistSessionRepository;
import com.niva.backend.receptionist.domain.SessionStatus;
import com.niva.backend.shared.security.Role;
import com.niva.backend.shared.tenancy.TenantContext;
import com.niva.backend.shared.tenancy.TenantContext.TenantScope;
import com.niva.backend.shared.web.ConflictException;
import com.niva.backend.shared.web.InvalidRequestException;
import com.niva.backend.shared.web.ResourceNotFoundException;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Urgent conversations as cases for the staff on duty. The assistant opens a case and can raise its urgency;
 * only staff take, hand over and resolve it. A case nobody takes in time is escalated.
 */
@Service
public class CareQueue {

	/** Those who take cases. */
	public static final Set<Role> CARERS = Set.of(Role.NURSE, Role.RECEPTIONIST, Role.HOSPITAL_ADMIN);

	private static final int OPEN_LIMIT = 100;

	private final CareCaseRepository cases;

	private final CareCaseEventRepository events;

	private final CareDutyRepository duty;

	private final ReceptionistSessionRepository sessions;

	private final StaffDirectory staff;

	private final StaffNames names;

	private final HospitalDirectory hospitals;

	private final ReceptionistProperties properties;

	private final ApplicationEventPublisher publisher;

	private final TransactionTemplate transactions;

	private final Clock clock;

	CareQueue(CareCaseRepository cases, CareCaseEventRepository events, CareDutyRepository duty,
			ReceptionistSessionRepository sessions, StaffDirectory staff, StaffNames names, HospitalDirectory hospitals,
			ReceptionistProperties properties, ApplicationEventPublisher publisher, TransactionTemplate transactions,
			Clock clock) {
		this.cases = cases;
		this.events = events;
		this.duty = duty;
		this.sessions = sessions;
		this.staff = staff;
		this.names = names;
		this.hospitals = hospitals;
		this.properties = properties;
		this.publisher = publisher;
		this.transactions = transactions;
		this.clock = clock;
	}

	/** In the transaction that stored the urgency of the conversation. */
	void urgencyRose(ReceptionistSession session, Instant now) {
		var urgency = session.getUrgency();
		Instant due = now.plus(this.properties.care().responseTime(urgency));
		CareCase careCase = this.cases.findOpenOfSession(session.getId()).orElse(null);
		if (careCase == null) {
			save(CareCase.open(session.getId(), urgency, now, due));
		}
		else if (careCase.raise(urgency, now, due)) {
			save(careCase);
		}
	}

	/** A member of staff took the conversation over from the urgent list: they take its case too. */
	void conversationTakenOver(UUID sessionId, UUID userId) {
		this.cases.findOpenOfSession(sessionId).ifPresent(careCase -> {
			if (careCase.getAssignedTo() == null) {
				careCase.take(userId, this.clock.instant());
				save(careCase);
			}
		});
	}

	@Transactional(readOnly = true)
	public List<CareCase> open() {
		return this.cases.findOpen(Pageable.ofSize(OPEN_LIMIT));
	}

	@Transactional(readOnly = true)
	public Page<CareCase> resolved(Pageable pageable) {
		return this.cases.findResolved(pageable);
	}

	@Transactional(readOnly = true)
	public CareCase get(UUID caseId) {
		return this.cases.findOne(caseId).orElseThrow(() -> new ResourceNotFoundException("Case"));
	}

	@Transactional(readOnly = true)
	public List<CareCaseEvent> history(UUID caseId) {
		return this.events.findByCaseIdOrderByAtAscIdAsc(get(caseId).getId());
	}

	/** The member of staff answers the caller from now on; the assistant stops. */
	@Transactional
	public CareCase take(UUID caseId, UUID userId) {
		CareCase careCase = get(caseId);
		Instant now = this.clock.instant();
		change(() -> careCase.take(userId, now));
		ReceptionistSession session = session(careCase);
		if (session.getStatus() != SessionStatus.ENDED && session.getTakenOverBy() == null) {
			session.takeOver(userId, now);
		}
		else if (session.getStatus() != SessionStatus.ENDED) {
			session.passTo(userId, now);
		}
		return save(careCase);
	}

	@Transactional
	public CareCase handOver(UUID caseId, UUID actorId, boolean admin, UUID toUser) {
		StaffMember receiver = this.staff.find(toUser)
			.filter(member -> member.active() && CARERS.contains(member.role()))
			.orElseThrow(() -> new InvalidRequestException("Hand the case to an active nurse, receptionist or admin"));
		CareCase careCase = get(caseId);
		Instant now = this.clock.instant();
		change(() -> careCase.handOver(actorId, admin, receiver.id(), now));
		ReceptionistSession session = session(careCase);
		if (session.getStatus() != SessionStatus.ENDED) {
			session.passTo(receiver.id(), now);
		}
		return save(careCase);
	}

	/** Only staff clear a case. A conversation waiting for staff ends with it. */
	@Transactional
	public CareCase resolve(UUID caseId, UUID actorId, CareOutcome outcome, String note) {
		CareCase careCase = get(caseId);
		Instant now = this.clock.instant();
		change(() -> careCase.resolve(actorId, outcome, note, now));
		ReceptionistSession session = session(careCase);
		if (session.getStatus() == SessionStatus.HANDOFF) {
			session.end(now);
		}
		return save(careCase);
	}

	@Scheduled(fixedDelayString = "${niva.receptionist.care.escalation-poll-interval:20s}")
	public void escalateOverdue() {
		for (HospitalInfo hospital : this.hospitals.activeHospitals()) {
			TenantContext.runAs(TenantScope.hospital(hospital.id()), () -> this.transactions.executeWithoutResult(status -> {
				Instant now = this.clock.instant();
				for (CareCase careCase : this.cases.findOverdue(now)) {
					if (careCase.escalateIfOverdue(now)) {
						save(careCase);
					}
				}
			}));
		}
	}

	/** Colleagues who can take a case, and whether they are on duty. */
	@Transactional(readOnly = true)
	public List<Carer> carers() {
		Map<UUID, Instant> onDuty = onDuty();
		return this.staff.withRoles(CARERS)
			.stream()
			.map(member -> new Carer(member.id(), member.displayName(), member.role(), onDuty.get(member.id())))
			.toList();
	}

	@Transactional
	public void setOnDuty(UUID userId, boolean on) {
		var current = this.duty.findByUserId(userId);
		if (on && current.isEmpty()) {
			this.duty.save(CareDuty.start(userId, this.clock.instant()));
		}
		else if (!on) {
			current.ifPresent(this.duty::delete);
		}
	}

	@Transactional(readOnly = true)
	public Map<UUID, String> namesOf(Collection<UUID> ids) {
		// Null keys are looked up for cases nobody has: a HashMap allows that.
		return ids.isEmpty() ? new java.util.HashMap<>() : new java.util.HashMap<>(this.names.namesOf(ids));
	}

	@Transactional(readOnly = true)
	public ReceptionistSession session(CareCase careCase) {
		return this.sessions.findOne(careCase.getSessionId())
			.orElseThrow(() -> new ResourceNotFoundException("Conversation"));
	}

	private Map<UUID, Instant> onDuty() {
		return this.duty.findAllByOrderBySince()
			.stream()
			.collect(java.util.stream.Collectors.toMap(CareDuty::getUserId, CareDuty::getSince));
	}

	private static void change(Runnable change) {
		try {
			change.run();
		}
		catch (CareCaseConflict ex) {
			throw new ConflictException(ex.getMessage());
		}
	}

	private CareCase save(CareCase careCase) {
		CareCase saved = this.cases.save(careCase);
		List<CareCaseEvent> made = careCase.takeNewEvents();
		this.events.saveAll(made);
		if (!made.isEmpty()) {
			this.publisher.publishEvent(new CareCaseChanged(saved.getHospitalId() != null ? saved.getHospitalId()
					: TenantContext.requireHospitalId(), saved.getId(), saved.getSessionId(), saved.getState(),
					saved.getUrgency()));
		}
		return saved;
	}

	/** @param onDutySince null if not on duty */
	public record Carer(UUID id, String displayName, Role role, Instant onDutySince) {
	}

}
