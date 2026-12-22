package com.niva.backend.receptionist.web;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/** Only enough of the browser's name for patients to recognize their devices. The rest isn't stored. */
final class DeviceName {

	/** In this order: most browsers also name others that they are compatible with. */
	private static final Map<String, Pattern> BROWSERS = ordered("Edge", "Edg", "Samsung Internet", "SamsungBrowser",
			"Opera", "OPR/", "Firefox", "Firefox|FxiOS", "Chrome", "Chrome|CriOS", "Safari", "Safari");

	private static final Map<String, Pattern> DEVICES = ordered("iPhone", "iPhone", "iPad", "iPad", "Android",
			"Android", "Windows", "Windows", "Mac", "Macintosh", "Linux", "Linux");

	private DeviceName() {
	}

	static String of(String userAgent) {
		String agent = (userAgent != null) ? userAgent : "";
		return find(DEVICES, agent) + ", " + find(BROWSERS, agent);
	}

	private static String find(Map<String, Pattern> known, String agent) {
		return known.entrySet()
			.stream()
			.filter(entry -> entry.getValue().matcher(agent).find())
			.map(Map.Entry::getKey)
			.findFirst()
			.orElse("?");
	}

	private static Map<String, Pattern> ordered(String... namesAndPatterns) {
		Map<String, Pattern> result = new LinkedHashMap<>();
		for (int i = 0; i < namesAndPatterns.length; i += 2) {
			result.put(namesAndPatterns[i], Pattern.compile(namesAndPatterns[i + 1]));
		}
		return result;
	}

}
