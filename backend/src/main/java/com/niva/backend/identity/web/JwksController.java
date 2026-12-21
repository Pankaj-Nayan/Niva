package com.niva.backend.identity.web;

import java.time.Duration;
import java.util.Map;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Publishes the public signing key so the FastAPI services can verify access tokens. */
@RestController
class JwksController {

	private final Map<String, Object> publicJwkSet;

	JwksController(RSAKey jwtSigningKey) {
		this.publicJwkSet = new JWKSet(jwtSigningKey.toPublicJWK()).toJSONObject();
	}

	@GetMapping("/.well-known/jwks.json")
	ResponseEntity<Map<String, Object>> jwks() {
		return ResponseEntity.ok().cacheControl(CacheControl.maxAge(Duration.ofMinutes(5))).body(this.publicJwkSet);
	}

}
