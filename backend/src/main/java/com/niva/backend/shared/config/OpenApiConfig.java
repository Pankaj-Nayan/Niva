package com.niva.backend.shared.config;

import java.util.List;
import java.util.TreeSet;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.customizers.OpenApiCustomizer;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI metadata. Every operation requires a bearer token unless it is annotated with an
 * empty {@code @SecurityRequirements} (public endpoints). Docs are served only where
 * springdoc is enabled (dev profile).
 */
@Configuration(proxyBeanMethods = false)
class OpenApiConfig {

	static final String BEARER_SCHEME = "bearerAuth";

	@Bean
	OpenAPI nivaOpenApi() {
		return new OpenAPI()
			.info(new Info().title("Niva API")
				.version("v1")
				.description("Niva backend REST API. Errors use RFC 9457 problem details "
						+ "(application/problem+json)."))
			.components(new Components().addSecuritySchemes(BEARER_SCHEME,
					new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")))
			.addSecurityItem(new SecurityRequirement().addList(BEARER_SCHEME));
	}

	/**
	 * JSON responses always contain every property, so say so: generated clients then don't treat
	 * ids as optional. A property without a value is null.
	 */
	@Bean
	OpenApiCustomizer responsePropertiesAreRequired() {
		return api -> api.getComponents()
			.getSchemas()
			.forEach((name, schema) -> {
				if (schema.getProperties() != null && !name.endsWith("Request")) {
					schema.setRequired(List.copyOf(new TreeSet<String>(schema.getProperties().keySet())));
				}
			});
	}

}
