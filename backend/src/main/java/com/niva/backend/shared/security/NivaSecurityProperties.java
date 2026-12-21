package com.niva.backend.shared.security;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param publicApiDocs expose Swagger UI / OpenAPI docs without authentication (dev only)
 * @param cors CORS settings for the Next.js frontend
 */
@ConfigurationProperties("niva.security")
public record NivaSecurityProperties(boolean publicApiDocs, @DefaultValue Cors cors) {

	public record Cors(@DefaultValue("http://localhost:3000") List<String> allowedOrigins) {
	}

}
