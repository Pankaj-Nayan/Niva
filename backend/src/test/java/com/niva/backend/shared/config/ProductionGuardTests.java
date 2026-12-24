package com.niva.backend.shared.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

/** Checks the real application.yml and application-prod.yml. */
class ProductionGuardTests {

	private final ApplicationContextRunner prod = new ApplicationContextRunner()
		.withInitializer(new ConfigDataApplicationContextInitializer())
		.withUserConfiguration(ProductionGuard.class)
		.withPropertyValues("spring.profiles.active=prod", "NIVA_DB_URL=jdbc:mysql://db/niva",
				"NIVA_DB_USERNAME=niva", "NIVA_DB_PASSWORD=test", "NIVA_REDIS_HOST=redis",
				"NIVA_JWT_PRIVATE_KEY_LOCATION=file:private.pem", "NIVA_JWT_PUBLIC_KEY_LOCATION=file:public.pem",
				"NIVA_AI_RECEPTIONIST_URL=http://ai:8000", "NIVA_NOTIFICATION_FROM=no-reply@example.com", "NIVA_CORS_ALLOWED_ORIGINS=https://app.example.com",
				"NIVA_FRONTEND_BASE_URL=https://app.example.com",
				"NIVA_ENCRYPTION_KEY=test");

	@Test
	void theProductionDefaultsAreSafe() {
		this.prod.run(context -> {
			assertThat(context).hasNotFailed();
			assertThat(context.getEnvironment().getProperty("management.endpoints.web.exposure.include"))
				.isEqualTo("health,info");
			assertThat(context.getEnvironment().getProperty("springdoc.swagger-ui.enabled")).isEqualTo("false");
			assertThat(context.getEnvironment().getProperty("server.forward-headers-strategy")).isEqualTo("none");
			assertThat(context.getEnvironment().getProperty("logging.structured.format.console")).isEqualTo("ecs");
		});
	}

	@ParameterizedTest
	@ValueSource(strings = { "niva.identity.refresh-cookie.secure=false", "niva.security.jwt.generate-ephemeral-key=true",
			"niva.security.public-api-docs=true", "springdoc.api-docs.enabled=true", "niva.notification.log-content=true", "NIVA_SMS_SENDER=log", "NIVA_SMS_SENDER=twillio", "niva.encryption.development-key=true", "NIVA_ENCRYPTION_KEY=",
			"NIVA_MFA_REQUIRED_ROLES=PLATFORM_ADMIN", "NIVA_MFA_REQUIRED_ROLES=",
			"NIVA_CORS_ALLOWED_ORIGINS=http://localhost:3000", "NIVA_CORS_ALLOWED_ORIGINS=*",
			"NIVA_CORS_ALLOWED_ORIGINS=https://app.example.com,http://evil.example", "NIVA_FRONTEND_BASE_URL=",
			"niva.messaging.simulator=true", "niva.messaging.telegram-client=simulated",
			"NIVA_WEBHOOK_BASE_URL=http://api.example.com" })
	void unsafeSettingsStopTheStart(String setting) {
		this.prod.withPropertyValues(setting)
			.run(context -> assertThat(context).getFailure().hasMessageContaining("Unsafe production configuration"));
	}

	@Test
	void aRealSmsProviderIsAllowed() {
		this.prod.withPropertyValues("NIVA_SMS_SENDER=twilio").run(context -> assertThat(context).hasNotFailed());
	}

	@Test
	void messengersCanBeReceivedOverHttps() {
		this.prod.withPropertyValues("NIVA_WEBHOOK_BASE_URL=https://api.example.com", "NIVA_TWILIO_AUTH_TOKEN=x")
			.run(context -> assertThat(context).hasNotFailed());
	}

	@ParameterizedTest
	@CsvSource({ "ws://livekit.example.com,a-secret-of-at-least-thirty-two-chars", "wss://livekit.example.com,short" })
	void voiceCallsNeedEncryptionAndALongSecret(String url, String secret) {
		this.prod.withPropertyValues("NIVA_LIVEKIT_URL=" + url, "NIVA_LIVEKIT_API_KEY=key", "NIVA_LIVEKIT_API_SECRET=" + secret)
			.run(context -> assertThat(context).getFailure().hasMessageContaining("niva.receptionist.voice"));
	}

	@Test
	void voiceCallsCanBeOffered() {
		this.prod
			.withPropertyValues("NIVA_LIVEKIT_URL=wss://livekit.example.com", "NIVA_LIVEKIT_API_KEY=key",
					"NIVA_LIVEKIT_API_SECRET=a-secret-of-at-least-thirty-two-chars")
			.run(context -> assertThat(context).hasNotFailed());
	}

	@Test
	void missingSettingsAreAllNamed() {
		new ApplicationContextRunner().withInitializer(new ConfigDataApplicationContextInitializer())
			.withUserConfiguration(ProductionGuard.class)
			.withPropertyValues("spring.profiles.active=prod")
			.run(context -> assertThat(context).getFailure()
				.hasMessageContainingAll("spring.datasource.url is not set", "niva.notification.from is not set",
						"niva.receptionist.ai-url is not set", "niva.security.cors.allowed-origins is not set"));
	}

	@ParameterizedTest
	@CsvSource({ "'prod,demo'", "'dev,prod'", "'demo,prod'" })
	void developmentProfilesStopTheStart(String profiles) {
		this.prod.withPropertyValues("spring.profiles.active=" + profiles)
			.run(context -> assertThat(context).getFailure().hasMessageContaining("can't be combined with prod"));
	}

}
