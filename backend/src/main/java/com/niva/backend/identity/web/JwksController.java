package com.niva.backend.identity.web;

import java.time.Duration;
import java.util.Map;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Publishes the public signing key so the FastAPI services can verify access tokens. */
@RestController
@Tag(name = "Authentication")
class JwksController {

	private final Map<String, Object> publicJwkSet;

	JwksController(RSAKey jwtSigningKey) {
		this.publicJwkSet = new JWKSet(jwtSigningKey.toPublicJWK()).toJSONObject();
	}

	@Operation(summary = "Public JWT signing keys (JWKS)",
			description = "Used by internal services to verify access tokens locally.")
	@SecurityRequirements
	@GetMapping("/.well-known/jwks.json")
	ResponseEntity<Map<String, Object>> jwks() {
		return ResponseEntity.ok().cacheControl(CacheControl.maxAge(Duration.ofMinutes(5))).body(this.publicJwkSet);
	}

}
