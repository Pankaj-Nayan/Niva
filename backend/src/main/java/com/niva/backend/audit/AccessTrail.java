package com.niva.backend.audit;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.niva.backend.shared.tenancy.TenantContext;
import com.niva.backend.shared.web.CorrelationIdFilter;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Records who viewed or changed patient data. The actor and the hospital come from the verified token.
 * If an entry can't be written, the request fails: nobody sees or changes a patient unnoticed.
 */
@Service
public class AccessTrail {

	private static final int ROWS_PER_STATEMENT = 500;

	private final JdbcTemplate jdbc;

	private final Clock clock;

	AccessTrail(JdbcTemplate jdbc, Clock clock) {
		this.jdbc = jdbc;
		this.clock = clock;
	}

	/** In the transaction of the change, so that neither exists without the other. */
	@Transactional(propagation = Propagation.MANDATORY)
	public void changed(AccessAction action, AccessedRecord record) {
		write(action, List.of(new Entry(UUID.randomUUID(), record)), Actor.current(), this.clock.instant(), null);
	}

	/**
	 * Every time. Nobody is authenticated yet, so the caller names the conversation that starts.
	 * @param conversation the demo patient's, the actor of what follows
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public void demoSignIn(AccessedRecord patient, UUID conversation) {
		write(AccessAction.DEMO_SIGN_IN, List.of(new Entry(UUID.randomUUID(), patient)),
				new Actor(Actor.Type.PATIENT, conversation), this.clock.instant(), null);
	}

	/** Every time, with the reason: unlike viewing, a reveal is a decision of the person. */
	@Transactional
	public void revealed(AccessedRecord record, RevealReason reason) {
		write(AccessAction.REVEALED, List.of(new Entry(UUID.randomUUID(), record)), Actor.current(), this.clock.instant(),
				reason);
	}

	/** Pages refresh themselves, so the same person viewing the same record counts once per hour. */
	@Transactional(isolation = Isolation.READ_COMMITTED)
	public void viewed(Collection<AccessedRecord> records) {
		if (records.isEmpty()) {
			return;
		}
		Instant now = this.clock.instant();
		Actor actor = Actor.current();
		String who = TenantContext.requireHospitalId() + "|" + actor + "|" + now.truncatedTo(ChronoUnit.HOURS) + "|";
		// Always in the same order, so that two requests can't wait for each other's rows.
		List<Entry> entries = records.stream()
			.distinct()
			.map(record -> new Entry(UUID.nameUUIDFromBytes((who + record).getBytes(StandardCharsets.UTF_8)), record))
			.sorted(Comparator.comparing(Entry::id))
			.toList();
		for (int from = 0; from < entries.size(); from += ROWS_PER_STATEMENT) {
			write(AccessAction.VIEWED, entries.subList(from, Math.min(from + ROWS_PER_STATEMENT, entries.size())),
					actor, now, null);
		}
	}

	public void viewed(AccessedRecord record) {
		viewed(List.of(record));
	}

	private void write(AccessAction action, List<Entry> entries, Actor actor, Instant now, RevealReason reason) {
		String hospitalId = TenantContext.requireHospitalId().toString();
		LocalDateTime createdAt = LocalDateTime.ofInstant(now, ZoneOffset.UTC);
		List<Object> values = new ArrayList<>();
		for (Entry entry : entries) {
			AccessedRecord record = entry.record();
			Collections.addAll(values, entry.id().toString(), hospitalId, actor.type().name(), text(actor.id()),
					action.name(), record.type().name(), record.id().toString(), text(record.patientId()),
					CorrelationIdFilter.current(), createdAt, (reason != null) ? reason.name() : null);
		}
		String row = "(uuid_to_bin(?), uuid_to_bin(?), ?, uuid_to_bin(?), ?, ?, uuid_to_bin(?), uuid_to_bin(?), ?, ?, ?)";
		this.jdbc.update("insert into access_log (id, hospital_id, actor_type, actor_id, action, record_type, record_id, "
				+ "patient_id, correlation_id, created_at, reason) values "
				+ String.join(", ", Collections.nCopies(entries.size(), row))
				+ " on duplicate key update id = access_log.id", values.toArray());
	}

	private static String text(UUID id) {
		return (id != null) ? id.toString() : null;
	}

	private record Entry(UUID id, AccessedRecord record) {
	}

}
