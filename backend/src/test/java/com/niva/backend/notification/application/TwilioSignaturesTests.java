package com.niva.backend.notification.application;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TwilioSignaturesTests {

	private static final String TOKEN = "12345";

	private static final String PATH = "/api/v1/webhooks/twilio/whatsapp";

	private final TwilioSignatures signatures = new TwilioSignatures(
			new MessagingProperties("https://api.hospital.example/", TOKEN, "http", false));

	@Test
	void signsTheAddressAndTheParametersSortedByName() throws Exception {
		Map<String, String> form = new LinkedHashMap<>();
		form.put("To", "whatsapp:+919800000000");
		form.put("Body", "Hello");
		form.put("From", "whatsapp:+919876543210");
		// As Twilio documents it: the URL, then each name and value, sorted by name, without separators.
		String signed = "https://api.hospital.example" + PATH
				+ "BodyHelloFromwhatsapp:+919876543210Towhatsapp:+919800000000";

		assertThat(this.signatures.isSigned(PATH, form, hmac(signed, TOKEN))).isTrue();
	}

	@Test
	void refusesWhatIsChangedOrSignedOtherwise() throws Exception {
		Map<String, String> form = Map.of("Body", "Hello");
		String signature = hmac("https://api.hospital.example" + PATH + "BodyHello", TOKEN);

		assertThat(this.signatures.isSigned(PATH, Map.of("Body", "Hello!"), signature)).isFalse();
		assertThat(this.signatures.isSigned("/api/v1/webhooks/twilio/other", form, signature)).isFalse();
		assertThat(this.signatures.isSigned(PATH, form, hmac("https://api.hospital.example" + PATH + "BodyHello",
				"other"))).isFalse();
		assertThat(this.signatures.isSigned(PATH, form, null)).isFalse();
	}

	@Test
	void acceptsNothingWithoutATokenOrAPublicAddress() throws Exception {
		Map<String, String> form = Map.of("Body", "Hello");
		String signature = hmac("https://api.hospital.example" + PATH + "BodyHello", TOKEN);

		assertThat(new TwilioSignatures(new MessagingProperties("https://api.hospital.example", "", "http", false))
			.isSigned(PATH, form, signature)).isFalse();
		assertThat(new TwilioSignatures(new MessagingProperties("", TOKEN, "http", false))
			.isSigned(PATH, form, signature)).isFalse();
	}

	private static String hmac(String data, String key) throws Exception {
		Mac mac = Mac.getInstance("HmacSHA1");
		mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
		return Base64.getEncoder().encodeToString(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
	}

}
