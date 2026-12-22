package com.niva.backend.notification.application;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.niva.backend.notification.domain.NotificationTemplate;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/** Fills {@code {{name}}} placeholders. All templates are loaded at startup, so a missing one fails fast. */
@Component
class TemplateRenderer {

	private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{(\\w+)}}");

	private final Map<NotificationTemplate, String> templates = new EnumMap<>(NotificationTemplate.class);

	TemplateRenderer() {
		for (NotificationTemplate template : NotificationTemplate.values()) {
			try {
				this.templates.put(template, new ClassPathResource(template.resourcePath())
					.getContentAsString(StandardCharsets.UTF_8)
					.replace("\r\n", "\n"));
			}
			catch (IOException ex) {
				throw new UncheckedIOException(ex);
			}
		}
	}

	Rendered render(NotificationTemplate template, Map<String, String> variables) {
		Matcher matcher = PLACEHOLDER.matcher(this.templates.get(template));
		StringBuilder text = new StringBuilder();
		while (matcher.find()) {
			String value = variables.get(matcher.group(1));
			if (value == null) {
				throw new IllegalArgumentException("Missing variable " + matcher.group(1) + " for " + template);
			}
			// No line breaks from data: they could forge headers through the subject.
			matcher.appendReplacement(text, Matcher.quoteReplacement(value.replaceAll("\\p{Cntrl}", " ")));
		}
		matcher.appendTail(text);
		int firstLineEnd = text.indexOf("\n");
		return new Rendered(text.substring(0, firstLineEnd), text.substring(firstLineEnd + 1));
	}

	record Rendered(String subject, String body) {
	}

}
