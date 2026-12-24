package com.niva.backend.notification.application;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

import com.niva.backend.notification.domain.NotificationTemplate;
import com.niva.backend.shared.i18n.Language;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.StringUtils;

/**
 * @param templates Twilio Content SIDs of the templates WhatsApp approved, as {@code TEMPLATE:LANGUAGE=HX...},
 *     comma-separated. A message without one goes by SMS.
 * @param maxAttempts attempts on WhatsApp before the message goes by SMS
 * @param twilioMessagingUrl where Twilio lists the WhatsApp senders
 */
@ConfigurationProperties("niva.notification.whatsapp")
record WhatsAppProperties(@DefaultValue("") String templates, @DefaultValue("2") int maxAttempts,
		@DefaultValue("https://messaging.twilio.com") String twilioMessagingUrl) {

	private static final Pattern ENTRY = Pattern.compile("([A-Z_]+):([A-Z]+)=(HX[0-9a-fA-F]{32})");

	/** A typing error fails at start, not when a patient should get a message. */
	WhatsAppProperties {
		parse(templates);
	}

	Optional<String> templateId(NotificationTemplate template, Language language) {
		return Optional.ofNullable(parse(this.templates).get(key(template, language)));
	}

	/** Says what is wrong without quoting a SID. */
	private static Map<String, String> parse(String templates) {
		Map<String, String> ids = new HashMap<>();
		for (String entry : StringUtils.commaDelimitedListToStringArray(templates)) {
			var matcher = ENTRY.matcher(entry.strip());
			if (!matcher.matches()) {
				throw new IllegalStateException("NIVA_WHATSAPP_TEMPLATES: each entry must be TEMPLATE:LANGUAGE=HX "
						+ "followed by 32 hexadecimal digits");
			}
			ids.put(key(NotificationTemplate.valueOf(matcher.group(1)), Language.valueOf(matcher.group(2))),
					matcher.group(3));
		}
		return Map.copyOf(ids);
	}

	private static String key(NotificationTemplate template, Language language) {
		return template.name() + ":" + language.name();
	}

}
