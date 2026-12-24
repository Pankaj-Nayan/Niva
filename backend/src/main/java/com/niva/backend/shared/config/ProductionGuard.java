package com.niva.backend.shared.config;

import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.context.EnvironmentAware;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;
import org.springframework.util.PlaceholderResolutionException;
import org.springframework.util.StringUtils;

/**
 * Stops the application from starting with the {@code prod} profile and settings that are only
 * safe on a developer's machine, or without required ones. Environment variables can override
 * every property, so checking {@code application-prod.yml} alone is not enough.
 * <p>
 * It is a bean factory post-processor so that it runs before anything connects or migrates.
 */
@Component
@Profile("prod")
class ProductionGuard implements BeanFactoryPostProcessor, EnvironmentAware {

	private static final List<String> REQUIRED = List.of("spring.datasource.url", "spring.datasource.username",
			"spring.datasource.password", "spring.data.redis.host", "niva.receptionist.ai-url",
			"niva.notification.from", "niva.notification.frontend-base-url", "niva.security.cors.allowed-origins",
			"niva.encryption.key", "niva.security.jwt.private-key-location", "niva.security.jwt.public-key-location");

	private Environment environment;

	/** Post-processors are created too early for constructor injection. */
	@Override
	public void setEnvironment(Environment environment) {
		this.environment = environment;
	}

	@Override
	public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory) {
		check(this.environment);
	}

	private static void check(Environment environment) {
		List<String> problems = new ArrayList<>();
		if (environment.acceptsProfiles(Profiles.of("dev | demo | test"))) {
			problems.add("the profiles dev, demo and test can't be combined with prod");
		}
		for (String property : REQUIRED) {
			if (value(environment, property).isBlank()) {
				problems.add(property + " is not set");
			}
		}
		requireValue(environment, "niva.identity.refresh-cookie.secure", "true", problems);
		requireValue(environment, "niva.receptionist.patient-chat.secure-cookie", "true", problems);
		requireValue(environment, "niva.encryption.development-key", "false", problems);
		List<String> mfaRoles = List.of(StringUtils.commaDelimitedListToStringArray(value(environment, "niva.identity.mfa.required-roles")));
		if (!mfaRoles.containsAll(List.of("HOSPITAL_ADMIN", "PLATFORM_ADMIN"))) {
			problems.add("niva.identity.mfa.required-roles must contain HOSPITAL_ADMIN and PLATFORM_ADMIN");
		}
		requireValue(environment, "niva.security.jwt.generate-ephemeral-key", "false", problems);
		requireValue(environment, "niva.security.public-api-docs", "false", problems);
		requireValue(environment, "springdoc.api-docs.enabled", "false", problems);
		requireValue(environment, "niva.notification.log-content", "false", problems);
		// A typing error would otherwise look like no provider.
		if (!List.of("none", "twilio").contains(value(environment, "niva.notification.sms-sender"))) {
			problems.add("niva.notification.sms-sender must be none or twilio");
		}
		if (!List.of("none", "twilio").contains(value(environment, "niva.notification.whatsapp-sender"))) {
			problems.add("niva.notification.whatsapp-sender must be none or twilio");
		}
		requireValue(environment, "niva.messaging.simulator", "false", problems);
		requireValue(environment, "niva.messaging.telegram-client", "http", problems);
		String webhooks = value(environment, "niva.messaging.webhook-base-url");
		if (!webhooks.isBlank() && !webhooks.startsWith("https://")) {
			problems.add("niva.messaging.webhook-base-url must use https");
		}
		String livekit = value(environment, "niva.receptionist.voice.livekit-url");
		if (!livekit.isBlank()) {
			if (!livekit.startsWith("wss://")) {
				problems.add("niva.receptionist.voice.livekit-url must use wss");
			}
			if (value(environment, "niva.receptionist.voice.api-secret").length() < 32) {
				problems.add("niva.receptionist.voice.api-secret must have 32 characters or more");
			}
		}
		requireHttps(environment, "niva.security.cors.allowed-origins", problems);
		requireHttps(environment, "niva.notification.frontend-base-url", problems);
		if (!problems.isEmpty()) {
			throw new IllegalStateException("Unsafe production configuration: " + String.join("; ", problems));
		}
	}

	/** The value, or an empty text if it isn't set or refers to a variable that isn't. */
	private static String value(Environment environment, String property) {
		try {
			return environment.getProperty(property, "");
		}
		catch (PlaceholderResolutionException ex) {
			return "";
		}
	}

	private static void requireValue(Environment environment, String property, String expected, List<String> problems) {
		if (!expected.equals(environment.getProperty(property))) {
			problems.add(property + " must be " + expected);
		}
	}

	private static void requireHttps(Environment environment, String property, List<String> problems) {
		String[] urls = StringUtils.commaDelimitedListToStringArray(value(environment, property));
		for (String url : urls) {
			if (!url.strip().startsWith("https://")) {
				problems.add(property + " must contain https:// addresses only");
			}
		}
	}

}
