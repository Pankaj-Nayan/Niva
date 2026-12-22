package com.niva.backend.identity;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.niva.backend.hospital.domain.Hospital;
import com.niva.backend.identity.application.UserAccountService;
import com.niva.backend.identity.domain.User;
import com.niva.backend.notification.OutboundMessage;
import com.niva.backend.notification.application.NotificationDispatcher;
import com.niva.backend.shared.security.Role;
import com.niva.backend.support.IntegrationTest;
import com.niva.backend.support.RecordingNotificationSender;
import com.niva.backend.support.TestFixtures;
import com.niva.backend.support.TestFixtures.Session;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@IntegrationTest
class PasswordResetIntegrationTests {

	private static final Pattern TOKEN = Pattern.compile("/reset-password#token=(\\S+)");

	private static final String NEW_PASSWORD = "a-brand-new-password";

	@Autowired
	private MockMvc mvc;

	@Autowired
	private TestFixtures fixtures;

	@Autowired
	private RecordingNotificationSender sender;

	@Autowired
	private NotificationDispatcher dispatcher;

	@Autowired
	private UserAccountService accounts;

	@Autowired
	private JdbcTemplate jdbc;

	private Hospital hospital;

	private User user;

	/** Each test has its own address, so the per-IP limit doesn't couple tests. */
	private final String clientIp = "test-" + UUID.randomUUID();

	@BeforeEach
	void setUp() {
		this.hospital = this.fixtures.hospital();
		this.user = this.fixtures.user(Role.RECEPTIONIST, this.hospital.getId());
	}

	@Test
	void linkSetsANewPasswordOnceAndEndsAllSessions() throws Exception {
		Session session = this.fixtures.login(this.user);
		request(this.user.getEmail()).andExpect(status().isAccepted());
		String token = deliveredToken(this.user);

		Map<String, Object> outbox = this.jdbc.queryForMap("select n.* from notifications n where n.hospital_id = uuid_to_bin(?)",
				this.hospital.getId().toString());
		assertThat(outbox).containsEntry("status", "SENT").containsEntry("variables", null);
		assertThat(resetRows(this.user)).singleElement()
			.satisfies(row -> assertThat(row.get("token_hash")).asString().hasSize(64).isNotEqualTo(token));

		confirm(token, NEW_PASSWORD).andExpect(status().isNoContent());

		this.fixtures.get("/api/v1/users/me", session).andExpect(status().isUnauthorized());
		login(TestFixtures.PASSWORD).andExpect(status().isUnauthorized());
		login(NEW_PASSWORD).andExpect(status().isOk());
		this.mvc.perform(post("/api/v1/auth/refresh").cookie(session.refreshCookie()))
			.andExpect(status().isUnauthorized());
		confirm(token, "yet-another-password").andExpect(status().isBadRequest());
	}

	@Test
	void unknownDisabledAndSuspendedAccountsGetTheSameAnswerButNoMail() throws Exception {
		User disabled = this.fixtures.user(Role.DOCTOR, this.hospital.getId());
		this.jdbc.update("update identity_users set status = 'DISABLED' where email = ?", disabled.getEmail());
		Hospital suspended = this.fixtures.hospital();
		User locked = this.fixtures.user(Role.DOCTOR, suspended.getId());
		this.jdbc.update("update hospitals set status = 'SUSPENDED' where code = ?", suspended.getCode());
		String unknown = TestFixtures.uniqueEmail();

		for (String email : List.of(unknown, disabled.getEmail(), locked.getEmail(), this.user.getEmail())) {
			request(email).andExpect(status().isAccepted()).andExpect(content().string(""));
		}
		deliveredToken(this.user);
		Awaitility.await().during(Duration.ofMillis(300)).until(() -> resetRows(disabled).isEmpty());

		for (String email : List.of(unknown, disabled.getEmail(), locked.getEmail())) {
			assertThat(this.sender.sentTo(email)).isEmpty();
		}
		assertThat(resetRows(disabled)).isEmpty();
		assertThat(resetRows(locked)).isEmpty();
	}

	@Test
	void expiredLinkIsRefused() throws Exception {
		request(this.user.getEmail());
		String token = deliveredToken(this.user);
		assertThat(resetRows(this.user)).singleElement()
			.satisfies(row -> assertThat(Duration.between((java.time.temporal.Temporal) row.get("created_at"),
					(java.time.temporal.Temporal) row.get("expires_at")))
				.isEqualTo(Duration.ofHours(1)));

		this.jdbc.update("update identity_password_resets set expires_at = created_at where user_id = "
				+ "(select id from identity_users where email = ?)", this.user.getEmail());

		confirm(token, NEW_PASSWORD).andExpect(status().isBadRequest());
		login(TestFixtures.PASSWORD).andExpect(status().isOk());
	}

	@Test
	void usingOneLinkInvalidatesTheOthers() throws Exception {
		request(this.user.getEmail());
		String first = deliveredToken(this.user);
		request(this.user.getEmail());
		awaitMessages(this.user, 2);
		String second = tokenIn(this.sender.sentTo(this.user.getEmail()).getLast());
		assertThat(second).isNotEqualTo(first);

		confirm(first, NEW_PASSWORD).andExpect(status().isNoContent());
		confirm(second, "yet-another-password").andExpect(status().isBadRequest());
	}

	@Test
	void requestsAreLimitedPerAddressWhetherOrNotItExists() throws Exception {
		for (String email : List.of(this.user.getEmail(), TestFixtures.uniqueEmail())) {
			for (int i = 0; i < 3; i++) {
				requestFrom("test-" + UUID.randomUUID(), email).andExpect(status().isAccepted());
			}
			requestFrom("test-" + UUID.randomUUID(), email).andExpect(status().isTooManyRequests());
		}
	}

	@Test
	void requestsAndConfirmationsAreLimitedPerClient() throws Exception {
		for (int i = 0; i < 10; i++) {
			request(TestFixtures.uniqueEmail()).andExpect(status().isAccepted());
			confirm("guess-" + i, NEW_PASSWORD).andExpect(status().isBadRequest());
		}
		request(TestFixtures.uniqueEmail()).andExpect(status().isTooManyRequests());
		confirm("guess", NEW_PASSWORD).andExpect(status().isTooManyRequests());
	}

	@Test
	void weakPasswordLeavesTheLinkUsable() throws Exception {
		request(this.user.getEmail());
		String token = deliveredToken(this.user);
		confirm(token, "short").andExpect(status().isBadRequest());
		confirm(token, "\u0915".repeat(30)).andExpect(status().isBadRequest()); // over 72 bytes
		confirm(token, NEW_PASSWORD).andExpect(status().isNoContent());
	}

	@Test
	void platformAdminGetsALinkToo() throws Exception {
		User admin = this.fixtures.platformAdmin();
		request(admin.getEmail()).andExpect(status().isAccepted());
		Awaitility.await().until(() -> !this.sender.sentTo(admin.getEmail()).isEmpty());
		confirm(tokenIn(this.sender.sentTo(admin.getEmail()).getFirst()), NEW_PASSWORD)
			.andExpect(status().isNoContent());
	}

	@Test
	void resetChangesOnlyTheAccountItWasSentTo() throws Exception {
		User other = this.fixtures.user(Role.RECEPTIONIST, this.fixtures.hospital().getId());
		request(this.user.getEmail());
		confirm(deliveredToken(this.user), NEW_PASSWORD).andExpect(status().isNoContent());
		this.fixtures.login(other); // still the old password
		assertThat(this.accounts.getById(this.user.getId()).getHospitalId()).isEqualTo(this.hospital.getId());
	}

	private String deliveredToken(User recipient) {
		awaitMessages(recipient, 1);
		return tokenIn(this.sender.sentTo(recipient.getEmail()).getLast());
	}

	/** Dispatches repeatedly: a row that was committed this moment can still be locked and is skipped. */
	private void awaitMessages(User recipient, int count) {
		Awaitility.await().until(() -> {
			this.dispatcher.dispatchDue();
			return this.sender.sentTo(recipient.getEmail()).size() == count;
		});
	}

	private static String tokenIn(OutboundMessage message) {
		Matcher matcher = TOKEN.matcher(message.body());
		assertThat(matcher.find()).isTrue();
		return matcher.group(1);
	}

	private List<Map<String, Object>> resetRows(User owner) {
		return this.jdbc.queryForList("select * from identity_password_resets where user_id = "
				+ "(select id from identity_users where email = ?)", owner.getEmail());
	}

	private ResultActions request(String email) throws Exception {
		return requestFrom(this.clientIp, email);
	}

	private ResultActions requestFrom(String ip, String email) throws Exception {
		return send("/api/v1/auth/password-reset", ip, "{\"email\":\"%s\"}".formatted(email));
	}

	private ResultActions confirm(String token, String password) throws Exception {
		return send("/api/v1/auth/password-reset/confirm", this.clientIp,
				"{\"token\":\"%s\",\"password\":\"%s\"}".formatted(token, password));
	}

	private ResultActions login(String password) throws Exception {
		return send("/api/v1/auth/login", this.clientIp,
				"{\"email\":\"%s\",\"password\":\"%s\"}".formatted(this.user.getEmail(), password));
	}

	private ResultActions send(String path, String ip, String json) throws Exception {
		return this.mvc.perform(post(path).with(request -> {
			request.setRemoteAddr(ip);
			return request;
		}).contentType(MediaType.APPLICATION_JSON).content(json));
	}

}
