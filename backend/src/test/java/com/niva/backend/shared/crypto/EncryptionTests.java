package com.niva.backend.shared.crypto;

import java.util.Base64;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

class EncryptionTests {

	private static final String OLD = Base64.getEncoder().encodeToString("0123456789abcdef0123456789abcdef".getBytes());

	private static final String NEW = Base64.getEncoder().encodeToString("fedcba9876543210fedcba9876543210".getBytes());

	private final Encryption encryption = new Encryption(new EncryptionProperties(OLD, List.of(), false));

	@Test
	void valuesAreReadableOnlyWithKeyAndContext() {
		String stored = this.encryption.encrypt("ಗುಪ್ತ", "a.b");
		assertThat(stored).startsWith("v1.").isNotEqualTo(this.encryption.encrypt("ಗುಪ್ತ", "a.b"));
		assertThat(this.encryption.decrypt(stored, "a.b")).isEqualTo("ಗುಪ್ತ");
		assertThatIllegalStateException().isThrownBy(() -> this.encryption.decrypt(stored, "a.c"));
		assertThatIllegalStateException().isThrownBy(() -> this.encryption.decrypt("ಗುಪ್ತ", "a.b"))
			.withMessageNotContaining("ಗುಪ್ತ");
		int last = stored.length() - 3;
		String changed = stored.substring(0, last) + (stored.charAt(last) == 'A' ? 'B' : 'A') + stored.substring(last + 1);
		assertThatIllegalStateException().isThrownBy(() -> this.encryption.decrypt(changed, "a.b"));
	}

	@Test
	void replacedKeysStillReadOldValues() {
		String stored = this.encryption.encrypt("x", "a.b");
		assertThat(new Encryption(new EncryptionProperties(NEW, List.of(OLD), false)).decrypt(stored, "a.b"))
			.isEqualTo("x");
		assertThatIllegalStateException()
			.isThrownBy(() -> new Encryption(new EncryptionProperties(NEW, List.of(), false)).decrypt(stored, "a.b"))
			.withMessageContaining("is not configured");
	}

	@Test
	void missingAndMalformedKeysStopTheStartWithoutBeingPrinted() {
		assertThatIllegalStateException().isThrownBy(() -> new Encryption(new EncryptionProperties("", List.of(), false)));
		assertThatIllegalStateException()
			.isThrownBy(() -> new Encryption(new EncryptionProperties("c2hvcnQ=", List.of(), false)))
			.withMessageNotContaining("c2hvcnQ=");
		assertThatIllegalStateException()
			.isThrownBy(() -> new Encryption(new EncryptionProperties("not base64!", List.of(), false)))
			.withMessageNotContaining("not base64!");
	}

}
