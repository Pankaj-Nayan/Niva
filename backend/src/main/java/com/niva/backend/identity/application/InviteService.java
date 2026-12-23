package com.niva.backend.identity.application;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.niva.backend.department.DepartmentDirectory;
import com.niva.backend.department.DepartmentInfo;
import com.niva.backend.hospital.HospitalDirectory;
import com.niva.backend.hospital.HospitalOnboarded;
import com.niva.backend.identity.InviteAccepted;
import com.niva.backend.identity.InviteTokens;
import com.niva.backend.identity.StaffInvited;
import com.niva.backend.identity.application.IdentityExceptions.EmailAlreadyRegisteredException;
import com.niva.backend.identity.application.IdentityExceptions.HospitalSuspendedException;
import com.niva.backend.identity.application.IdentityExceptions.InvalidInviteException;
import com.niva.backend.identity.application.IdentityExceptions.InviteAlreadyPendingException;
import com.niva.backend.identity.application.IdentityExceptions.InviteNotFoundException;
import com.niva.backend.identity.application.IdentityExceptions.InviteNotPendingException;
import com.niva.backend.identity.application.IdentityExceptions.RoleNotInvitableException;
import com.niva.backend.identity.application.IdentityExceptions.TooManyInviteAttemptsException;
import com.niva.backend.identity.domain.Invite;
import com.niva.backend.identity.domain.InviteRepository;
import com.niva.backend.identity.domain.InviteStatus;
import com.niva.backend.identity.domain.User;
import com.niva.backend.shared.ratelimit.RateLimiter;
import com.niva.backend.shared.security.Role;
import com.niva.backend.shared.tenancy.TenantContext;
import com.niva.backend.shared.tenancy.TenantContext.TenantScope;
import com.niva.backend.shared.web.InvalidRequestException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Staff invites. Who may invite whom is decided by the {@link Inviter}: platform admins invite
 * hospital admins, hospital admins invite doctors and receptionists into their own hospital, and
 * nobody can invite a platform admin.
 */
@Service
public class InviteService implements InviteTokens {

	private static final Logger log = LoggerFactory.getLogger(InviteService.class);

	private static final int TOKEN_BYTES = 32;

	private final SecureRandom random = new SecureRandom();

	private final InviteRepository invites;

	private final UserAccountService accounts;

	private final HospitalDirectory hospitals;

	private final DepartmentDirectory departments;

	private final RateLimiter rateLimiter;

	private final IdentityProperties.Invites settings;

	private final ApplicationEventPublisher events;

	private final TransactionTemplate transactions;

	private final Clock clock;

	InviteService(InviteRepository invites, UserAccountService accounts, HospitalDirectory hospitals,
			DepartmentDirectory departments, RateLimiter rateLimiter, IdentityProperties properties, ApplicationEventPublisher events,
			TransactionTemplate transactions, Clock clock) {
		this.invites = invites;
		this.accounts = accounts;
		this.hospitals = hospitals;
		this.departments = departments;
		this.rateLimiter = rateLimiter;
		this.settings = properties.invites();
		this.events = events;
		this.transactions = transactions;
		this.clock = clock;
	}

	/** Runs in the transaction that creates the hospital. */
	@EventListener
	void inviteFirstAdmin(HospitalOnboarded event) {
		invite(Inviter.PLATFORM, event.hospitalId(), event.adminEmail(), Role.HOSPITAL_ADMIN, null,
				event.createdBy());
	}

	@Transactional
	public Invite invite(Inviter inviter, UUID hospitalId, String email, Role role, UUID departmentId,
			UUID invitedBy) {
		if (!inviter.mayInvite(role)) {
			throw new RoleNotInvitableException();
		}
		requireActive(hospitalId);
		requireValidDepartment(role, departmentId);
		String normalizedEmail = UserAccountService.normalizeEmail(email);
		if (this.accounts.existsByEmail(normalizedEmail)) {
			throw new EmailAlreadyRegisteredException();
		}
		if (this.invites.existsOpen(hospitalId, normalizedEmail)) {
			throw new InviteAlreadyPendingException();
		}
		// The first token is discarded; the usable one is issued when the message is delivered.
		Invite invite = this.invites.saveAndFlush(Invite.create(hospitalId, normalizedEmail, role, departmentId,
				RefreshTokenService.hash(newToken()), invitedBy, this.clock.instant(), this.settings.ttl()));
		publish(invite);
		log.info("Invite {} ({}) created for hospital {} by {}", invite.getId(), role, hospitalId, invitedBy);
		return invite;
	}

	@Transactional(readOnly = true)
	public List<Invite> list(Inviter inviter, UUID hospitalId) {
		return this.invites.findByHospitalIdAndRoleInOrderByCreatedAtDesc(hospitalId, inviter.invitableRoles());
	}

	/** Sends a new link, valid for the full period again. Earlier links stop working. */
	@Transactional
	public Invite resend(Inviter inviter, UUID hospitalId, UUID inviteId) {
		requireActive(hospitalId);
		Invite invite = openInvite(inviter, hospitalId, inviteId);
		invite.replaceToken(RefreshTokenService.hash(newToken()));
		invite.extend(this.clock.instant(), this.settings.ttl());
		publish(invite);
		return invite;
	}

	@Transactional
	public Invite revoke(Inviter inviter, UUID hospitalId, UUID inviteId) {
		Invite invite = openInvite(inviter, hospitalId, inviteId);
		invite.revoke(this.clock.instant());
		return invite;
	}

	@Override
	@Transactional
	public Optional<String> issue(UUID inviteId) {
		return this.invites.findByIdForUpdate(inviteId)
			.filter(invite -> invite.status(this.clock.instant()) == InviteStatus.PENDING)
			.map(invite -> {
				String token = newToken();
				invite.replaceToken(RefreshTokenService.hash(token));
				return token;
			});
	}

	/**
	 * Creates the account. The caller is anonymous, so the hospital comes from the invite the
	 * secret token belongs to, and the rest runs in that hospital's scope.
	 */
	public User accept(String rawToken, String displayName, String password, String clientIp) {
		if (!this.rateLimiter.tryAcquire("invite-accept:" + clientIp, this.settings.maxAcceptAttemptsPerIp(),
				this.settings.acceptWindow())) {
			throw new TooManyInviteAttemptsException();
		}
		String tokenHash = RefreshTokenService.hash(rawToken);
		Invite found = TenantContext.callAs(TenantScope.platformWide(), () -> this.invites.findByTokenHash(tokenHash))
			.orElseThrow(() -> {
				log.info("Invite refused: unknown or replaced token");
				return new InvalidInviteException();
			});
		return TenantContext.callAs(TenantScope.hospital(found.getHospitalId()),
				() -> this.transactions.execute(status -> accept(found.getId(), tokenHash, displayName, password)));
	}

	private User accept(UUID inviteId, String tokenHash, String displayName, String password) {
		Instant now = this.clock.instant();
		Invite invite = this.invites.findByIdForUpdate(inviteId).orElseThrow(InvalidInviteException::new);
		boolean currentToken = invite.getTokenHash().equals(tokenHash);
		if (!currentToken || invite.status(now) != InviteStatus.PENDING) {
			log.info("Invite {} refused: status {}, token {}", inviteId, invite.status(now),
					currentToken ? "current" : "replaced");
			throw new InvalidInviteException();
		}
		requireActive(invite.getHospitalId());
		User user = this.accounts.createAccount(invite.getEmail(), password, displayName, invite.getRole(),
				invite.getHospitalId());
		invite.accept(now);
		this.events.publishEvent(new InviteAccepted(user.getId(), invite.getHospitalId(), invite.getRole().name(),
				invite.getDepartmentId(), user.getDisplayName()));
		log.info("Invite {} accepted by new user {}", inviteId, user.getId());
		return user;
	}

	private Invite openInvite(Inviter inviter, UUID hospitalId, UUID inviteId) {
		Invite invite = this.invites.findByIdForUpdate(inviteId)
			.filter(candidate -> candidate.getHospitalId().equals(hospitalId))
			.filter(candidate -> inviter.mayInvite(candidate.getRole()))
			.orElseThrow(InviteNotFoundException::new);
		if (!invite.isOpen()) {
			throw new InviteNotPendingException();
		}
		return invite;
	}

	private void requireValidDepartment(Role role, UUID departmentId) {
		if (departmentId == null) {
			return;
		}
		if (role != Role.DOCTOR) {
			throw new InvalidRequestException("Only doctors are invited into a department");
		}
		if (this.departments.find(departmentId).filter(DepartmentInfo::active).isEmpty()) {
			throw new InvalidRequestException("The department does not exist or is inactive");
		}
	}

	private void requireActive(UUID hospitalId) {
		if (!this.hospitals.isActive(hospitalId)) {
			throw new HospitalSuspendedException();
		}
	}

	private void publish(Invite invite) {
		this.events.publishEvent(new StaffInvited(invite.getId(), invite.getHospitalId(), invite.getEmail(),
				invite.getRole().name()));
	}

	private String newToken() {
		byte[] bytes = new byte[TOKEN_BYTES];
		this.random.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}

	/** On whose authority an invite is managed. */
	public enum Inviter {

		PLATFORM(List.of(Role.HOSPITAL_ADMIN)),

		HOSPITAL(List.of(Role.DOCTOR, Role.RECEPTIONIST, Role.NURSE));

		private final List<Role> invitableRoles;

		Inviter(List<Role> invitableRoles) {
			this.invitableRoles = invitableRoles;
		}

		public List<Role> invitableRoles() {
			return this.invitableRoles;
		}

		boolean mayInvite(Role role) {
			return this.invitableRoles.contains(role);
		}

	}

}
