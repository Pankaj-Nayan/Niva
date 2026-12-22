package com.niva.backend.notification.application;

import java.lang.Character.UnicodeScript;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import com.niva.backend.notification.NotificationChannel;
import com.niva.backend.notification.OutboundMessage;
import com.niva.backend.notification.application.TemplateRenderer.Rendered;
import com.niva.backend.notification.domain.Notification;
import com.niva.backend.notification.domain.NotificationStatus;
import com.niva.backend.notification.domain.NotificationTemplate;
import com.niva.backend.shared.i18n.Language;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;

import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class NotificationUnitTests {

	private static final Map<String, String> VARIABLES = Map.of("hospital", "City General", "role", "doctor", "link",
			"https://x/y", "patient", "Asha", "doctor", "Dr. Rao", "when", "Mon 5 Jan 2027, 10:00",
			"name", "Asha Rao");

	private final TemplateRenderer renderer = new TemplateRenderer();

	@ParameterizedTest
	@EnumSource(NotificationTemplate.class)
	void everyTemplateSaysTheSameInEveryLanguage(NotificationTemplate template) {
		for (Language language : Language.values()) {
			assertRendersCompletely(template, language);
		}
	}

	private void assertRendersCompletely(NotificationTemplate template, Language language) {
		Rendered text = this.renderer.render(template, language, VARIABLES);
		String all = text.subject() + text.body();
		// Every value the English text contains, and written in the language's own script.
		String english = this.renderer.render(template, Language.ENGLISH, VARIABLES).body();
		assertThat(VARIABLES.values()).filteredOn(english::contains).isNotEmpty().allMatch(all::contains);
		UnicodeScript script = switch (language) {
			case ENGLISH -> UnicodeScript.LATIN;
			case HINDI -> UnicodeScript.DEVANAGARI;
			case KANNADA -> UnicodeScript.KANNADA;
		};
		assertThat(text.body().codePoints().filter(c -> UnicodeScript.of(c) == script).count()).isGreaterThan(40);
		assertThat(text.subject()).isNotBlank().doesNotContain("{{", "\n");
		assertThat(text.body()).containsAnyOf("City General", "Asha Rao").doesNotContain("{{");
	}

	@Test
	void dataCannotInjectHeadersAndMissingValuesFail() {
		Map<String, String> hostile = Map.of("hospital", "Evil\r\nBcc: all@example.com", "role", "$1", "link", "l");
		Rendered text = this.renderer.render(NotificationTemplate.STAFF_INVITE, Language.ENGLISH, hostile);
		assertThat(text.subject()).doesNotContain("\r", "\n");
		assertThat(text.body()).contains("$1");
		assertThatIllegalArgumentException()
			.isThrownBy(() -> this.renderer.render(NotificationTemplate.STAFF_INVITE, Language.HINDI, Map.of()));
	}

	@Test
	void retriesBackOffExponentiallyThenGiveUp() {
		Instant now = Instant.parse("2027-01-01T00:00:00Z");
		Notification notification = Notification.create(UUID.randomUUID(), NotificationChannel.EMAIL,
				NotificationTemplate.STAFF_INVITE, Language.ENGLISH, "a@example.com", UUID.randomUUID(), "{}", now);
		Duration delay = Duration.ofMinutes(1);
		for (int minutes : new int[] { 1, 2 }) {
			notification.claim(now);
			notification.markFailed("X", 3, delay, now);
			assertThat(notification.getStatus()).isEqualTo(NotificationStatus.PENDING);
			assertThat(notification.getNextAttemptAt()).isEqualTo(now.plus(Duration.ofMinutes(minutes)));
		}
		notification.claim(now);
		notification.markFailed("X", 3, delay, now);
		assertThat(notification.getStatus()).isEqualTo(NotificationStatus.FAILED);
		assertThat(notification.getVariables()).isNull();
	}

	@Test
	void smtpSenderSendsPlainTextEmailOnly() {
		JavaMailSender mail = mock(JavaMailSender.class);
		SmtpNotificationSender sender = new SmtpNotificationSender(mail, new NotificationProperties("smtp",
				"no-reply@example.com", "http://localhost", false, 5, Duration.ofMinutes(1), Duration.ofDays(90)));

		sender.send(new OutboundMessage(UUID.randomUUID(), NotificationChannel.EMAIL, "a@example.com", "S", "B"));

		ArgumentCaptor<SimpleMailMessage> sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
		verify(mail).send(sent.capture());
		assertThat(sent.getValue().getFrom()).isEqualTo("no-reply@example.com");
		assertThat(sent.getValue().getTo()).containsExactly("a@example.com");
		assertThat(sender.supports(NotificationChannel.SMS)).isFalse();
	}

	@Test
	void messagesDoNotLeakContentThroughToString() {
		assertThat(new OutboundMessage(UUID.randomUUID(), NotificationChannel.EMAIL, "a@example.com", "S",
				"secret-link")
			.toString()).doesNotContain("a@example.com", "secret-link");
	}

}
