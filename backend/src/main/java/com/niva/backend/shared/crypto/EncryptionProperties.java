package com.niva.backend.shared.crypto;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param key 32 random bytes, Base64 encoded. Encrypts everything new
 * @param previousKeys former keys, only used to read what was encrypted with them
 * @param developmentKey use a key that is written in the source code. Refused in {@code prod}
 */
@ConfigurationProperties("niva.encryption")
public record EncryptionProperties(String key, @DefaultValue List<String> previousKeys,
		@DefaultValue("false") boolean developmentKey) {

	@Override
	public String toString() {
		return "EncryptionProperties[***]";
	}

}
