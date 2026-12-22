package com.niva.backend.identity.application;

import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.OptionalLong;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Time-based one-time codes (RFC 6238) with the settings all authenticator apps support. */
final class Totp {

	static final int SECRET_BYTES = 20;

	private static final int STEP_SECONDS = 30;

	private static final String BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";

	private Totp() {
	}

	/** The time step a code belongs to: the current one, or one before or after for clocks that differ. */
	static OptionalLong matchingStep(byte[] secret, String code, Instant now) {
		long current = now.getEpochSecond() / STEP_SECONDS;
		OptionalLong found = OptionalLong.empty();
		for (long step = current - 1; step <= current + 1; step++) {
			if (MessageDigest.isEqual(code(secret, step).getBytes(), code.getBytes())) {
				found = OptionalLong.of(step);
			}
		}
		return found;
	}

	static String codeAt(byte[] secret, Instant time) {
		return code(secret, time.getEpochSecond() / STEP_SECONDS);
	}

	private static String code(byte[] secret, long step) {
		try {
			Mac mac = Mac.getInstance("HmacSHA1");
			mac.init(new SecretKeySpec(secret, "HmacSHA1"));
			byte[] hash = mac.doFinal(ByteBuffer.allocate(Long.BYTES).putLong(step).array());
			int offset = hash[hash.length - 1] & 0x0f;
			int number = ByteBuffer.wrap(hash, offset, Integer.BYTES).getInt() & 0x7fffffff;
			return "%06d".formatted(number % 1_000_000);
		}
		catch (GeneralSecurityException ex) {
			throw new IllegalStateException(ex);
		}
	}

	static String base32(byte[] bytes) {
		StringBuilder result = new StringBuilder();
		int buffer = 0;
		int bits = 0;
		for (byte value : bytes) {
			buffer = (buffer << 8) | (value & 0xff);
			bits += 8;
			while (bits >= 5) {
				bits -= 5;
				result.append(BASE32.charAt((buffer >> bits) & 31));
			}
			buffer &= (1 << bits) - 1;
		}
		if (bits > 0) {
			result.append(BASE32.charAt((buffer << (5 - bits)) & 31));
		}
		return result.toString();
	}

	static byte[] fromBase32(String text) {
		ByteBuffer result = ByteBuffer.allocate(text.length() * 5 / 8);
		int buffer = 0;
		int bits = 0;
		for (char character : text.toCharArray()) {
			buffer = (buffer << 5) | BASE32.indexOf(character);
			bits += 5;
			if (bits >= 8) {
				bits -= 8;
				result.put((byte) (buffer >> bits));
				buffer &= (1 << bits) - 1;
			}
		}
		return result.array();
	}

}
