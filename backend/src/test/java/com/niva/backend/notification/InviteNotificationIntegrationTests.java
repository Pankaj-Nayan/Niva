package com.niva.backend.notification;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.niva.backend.hospital.domain.Hospital;
import com.niva.backend.notification.application.NotificationDispatcher;
import com.niva.backend.notification.domain.NotificationRepository;
import com.niva.backend.shared.security.Role;
import com.niva.backend.shared.tenancy.TenantContext;
import com.niva.backend.shared.tenancy.TenantContext.TenantScope;
import com.niva.backend.support.IntegrationTest;
import com.niva.backend.support.RecordingNotificationSender;
import com.niva.backend.support.TestFixtures;
import com.niva.backend.support.TestFixtures.Session;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@IntegrationTest
class InviteNotificationIntegrationTests {

	private static final Pattern TOKEN = Pattern.compile("/accept-invite#token=(\\S+)");

	@Autowired
	private TestFixtures fixtures;

	@Autowired
	private RecordingNotificationSender sender;

	@Autowired
	private NotificationDispatcher dispatcher;

	@Autowired
	private NotificationRepository notifications;

	@Autowired
	private JdbcTemplate jdbc;

	private Hospital hospital;

	private Session admin;

	private final String email = TestFixtures.uniqueEmail();

	@BeforeEach
	void setUp() throws Exception {
		this.hospital = this.fixtures.hospital();
		this.admin = this.fixtures.sessionOf(Role.HOSPITAL_ADMIN, this.hospital.getId());
	}

	@Test
	void inviteEmailContainsAWorkingLinkAndTheOutboxNeverHoldsTheToken() throws Exception {
		String inviteId = invite();
		assertThat((String) row(inviteId).get("variables")).doesNotContain("token");

		this.dispatcher.dispatchDue();
		this.dispatcher.dispatchDue(); // already sent: nothing more to do

		List<OutboundMessage> messages = this.sender.sentTo(this.email);
		assertThat(messages).hasSize(1);
		assertThat(messages.getFirst().body()).contains(this.hospital.getName(), "receptionist");
		assertThat(row(inviteId)).containsEntry("status", "SENT").containsEntry("variables", null);
		accept(tokenIn(messages.getFirst())).andExpect(status().isCreated());
	}

	@Test
	void failedDeliveryIsRetriedWithoutLeakingTheRecipient() throws Exception {
		String inviteId = invite();
		this.sender.failFor(this.email, true);
		this.dispatcher.dispatchDue();
		assertThat(row(inviteId)).containsEntry("status", "PENDING")
			.containsEntry("attempts", 1)
			.containsEntry("last_error", "IllegalStateException");

		this.sender.failFor(this.email, false);
		this.dispatcher.dispatchDue();
		assertThat(this.sender.sentTo(this.email)).isEmpty(); // backoff not over yet

		this.jdbc.update("update notifications set next_attempt_at = created_at where reference_id = uuid_to_bin(?)",
				inviteId);
		this.dispatcher.dispatchDue();
		assertThat(this.sender.sentTo(this.email)).hasSize(1);
		assertThat(row(inviteId)).containsEntry("status", "SENT").containsEntry("attempts", 2);
	}

	@Test
	void revokedInviteIsNotSent() throws Exception {
		String inviteId = invite();
		this.fixtures.post("/api/v1/invites/" + inviteId + "/revoke", this.admin, null).andExpect(status().isOk());
		this.dispatcher.dispatchDue();
		assertThat(this.sender.sentTo(this.email)).isEmpty();
		assertThat(row(inviteId)).containsEntry("status", "SKIPPED");
	}

	@Test
	void notificationsAreInvisibleToOtherHospitals() throws Exception {
		UUID inviteId = UUID.fromString(invite());
		UUID other = this.fixtures.hospital().getId();
		assertThat(TenantContext.callAs(TenantScope.hospital(this.hospital.getId()),
				() -> this.notifications.findByReferenceIdOrderByCreatedAt(inviteId)))
			.hasSize(1);
		assertThat(TenantContext.callAs(TenantScope.hospital(other),
				() -> this.notifications.findByReferenceIdOrderByCreatedAt(inviteId)))
			.isEmpty();
	}

	private String invite() throws Exception {
		return TestFixtures.read(this.fixtures
			.post("/api/v1/invites", this.admin, "{\"email\":\"%s\",\"role\":\"RECEPTIONIST\"}".formatted(this.email))
			.andExpect(status().isCreated()), "$.id");
	}

	private org.springframework.test.web.servlet.ResultActions accept(String token) throws Exception {
		return this.fixtures.post("/api/v1/invites/accept", null,
				"{\"token\":\"%s\",\"displayName\":\"R\",\"password\":\"%s\"}".formatted(token,
						TestFixtures.PASSWORD));
	}

	private Map<String, Object> row(String referenceId) {
		return this.jdbc.queryForMap("select * from notifications where reference_id = uuid_to_bin(?)", referenceId);
	}

	private static String tokenIn(OutboundMessage message) {
		Matcher matcher = TOKEN.matcher(message.body());
		assertThat(matcher.find()).isTrue();
		return matcher.group(1);
	}

}
