package com.niva.backend.shared.crypto;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * Encrypts single values before they are stored (AES-256-GCM, a new nonce each time). The result
 * names its key, so that keys can be replaced: {@code v1.<key id>.<nonce and ciphertext>}.
 * <p>
 * The context, for example the column, is authenticated: a value copied to another place can't be
 * decrypted there.
 */
@Component
public class Encryption {

	private static final String VERSION = "v1";

	private static final int NONCE_BYTES = 12;

	private static final int TAG_BITS = 128;

	private final SecureRandom random = new SecureRandom();

	private final Map<String, SecretKey> keys = new HashMap<>();

	private final String activeKeyId;

	Encryption(EncryptionProperties properties) {
		properties.previousKeys().stream().filter(StringUtils::hasText).forEach(key -> add(decode(key)));
		if (StringUtils.hasText(properties.key())) {
			this.activeKeyId = add(decode(properties.key()));
		}
		else if (properties.developmentKey()) {
			this.activeKeyId = add(sha256("niva development key, never use it for real data"));
		}
		else {
			throw new IllegalStateException("niva.encryption.key is not set (NIVA_ENCRYPTION_KEY)");
		}
	}

	public String encrypt(String plaintext, String context) {
		byte[] nonce = new byte[NONCE_BYTES];
		this.random.nextBytes(nonce);
		byte[] encrypted = run(Cipher.ENCRYPT_MODE, this.keys.get(this.activeKeyId), nonce, context,
				plaintext.getBytes(StandardCharsets.UTF_8));
		byte[] result = Arrays.copyOf(nonce, NONCE_BYTES + encrypted.length);
		System.arraycopy(encrypted, 0, result, NONCE_BYTES, encrypted.length);
		return VERSION + "." + this.activeKeyId + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(result);
	}

	public String decrypt(String stored, String context) {
		String[] parts = stored.split("\\.", 3);
		if (parts.length != 3 || !parts[0].equals(VERSION)) {
			throw new IllegalStateException("Not an encrypted value (" + context + ")");
		}
		SecretKey key = this.keys.get(parts[1]);
		if (key == null) {
			throw new IllegalStateException("Encryption key " + parts[1] + " is not configured");
		}
		byte[] bytes = Base64.getUrlDecoder().decode(parts[2]);
		return new String(run(Cipher.DECRYPT_MODE, key, Arrays.copyOf(bytes, NONCE_BYTES), context,
				Arrays.copyOfRange(bytes, NONCE_BYTES, bytes.length)), StandardCharsets.UTF_8);
	}

	/** Whether the value was made by {@link #encrypt} for this context. */
	boolean isEncrypted(String value, String context) {
		if (!value.startsWith(VERSION + ".")) {
			return false;
		}
		try {
			decrypt(value, context);
			return true;
		}
		catch (RuntimeException ex) {
			if (value.matches("v1\\.[0-9a-f]{8}\\.[A-Za-z0-9_-]{38,}")) {
				throw ex; // looks encrypted, but the key is missing: encrypting it again would hide that
			}
			return false;
		}
	}

	private static byte[] run(int mode, SecretKey key, byte[] nonce, String context, byte[] input) {
		try {
			Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
			cipher.init(mode, key, new GCMParameterSpec(TAG_BITS, nonce));
			cipher.updateAAD(context.getBytes(StandardCharsets.UTF_8));
			return cipher.doFinal(input);
		}
		catch (GeneralSecurityException ex) {
			throw new IllegalStateException("Encryption or decryption failed (" + context + ")", ex);
		}
	}

	private String add(byte[] key) {
		String id = HexFormat.of().formatHex(sha256(HexFormat.of().formatHex(key)), 0, 4);
		this.keys.put(id, new SecretKeySpec(key, "AES"));
		return id;
	}

	private static byte[] decode(String key) {
		byte[] bytes;
		try {
			bytes = Base64.getDecoder().decode(key.strip());
		}
		catch (IllegalArgumentException ex) {
			throw new IllegalStateException("An encryption key is not valid Base64"); // without the key
		}
		if (bytes.length != 32) {
			throw new IllegalStateException("An encryption key must have 32 bytes (openssl rand -base64 32)");
		}
		return bytes;
	}

	private static byte[] sha256(String value) {
		try {
			return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
		}
		catch (GeneralSecurityException ex) {
			throw new IllegalStateException(ex);
		}
	}

}
