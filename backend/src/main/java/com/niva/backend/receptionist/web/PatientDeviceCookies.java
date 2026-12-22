package com.niva.backend.receptionist.web;

import java.time.Duration;
import java.util.UUID;

import com.niva.backend.receptionist.application.PatientDevices.SignedIn;
import com.niva.backend.receptionist.application.PatientVerification.PatientAccess;
import com.niva.backend.receptionist.application.ReceptionistProperties;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.util.WebUtils;

/**
 * The token of a patient's device travels only in a cookie that scripts can't read. Its path contains
 * the hospital, so a phone can be signed in at several hospitals, and each gets only its own.
 */
@Component
class PatientDeviceCookies {

	private static final String NAME = "niva_patient";

	private final boolean secure;

	PatientDeviceCookies(ReceptionistProperties properties) {
		this.secure = properties.patientChat().secureCookie();
	}

	ResponseEntity<PatientTokenResponse> respond(String slug, SignedIn signedIn) {
		ResponseEntity.BodyBuilder response = ResponseEntity.ok().cacheControl(CacheControl.noStore());
		if (signedIn.deviceToken() != null) {
			response.header(HttpHeaders.SET_COOKIE, cookie(slug, signedIn.deviceToken(), signedIn.rememberedFor()));
		}
		PatientAccess access = signedIn.access();
		return response
			.body(new PatientTokenResponse(access.token(), access.validFor().toSeconds(), access.conversationId()));
	}

	<T> ResponseEntity<T> removed(String slug) {
		return ResponseEntity.noContent()
			.cacheControl(CacheControl.noStore())
			.header(HttpHeaders.SET_COOKIE, cookie(slug, "", Duration.ZERO))
			.build();
	}

	String read(HttpServletRequest request) {
		Cookie cookie = WebUtils.getCookie(request, NAME);
		return (cookie != null && !cookie.getValue().isBlank()) ? cookie.getValue() : null;
	}

	private String cookie(String slug, String value, Duration maxAge) {
		return ResponseCookie.from(NAME, value)
			.httpOnly(true)
			.secure(this.secure)
			.sameSite("Strict")
			.path("/api/v1/public/hospitals/" + slug + "/session")
			.maxAge(maxAge)
			.build()
			.toString();
	}

	record PatientTokenResponse(String token, @Schema(description = "Seconds") long expiresIn,
			@Schema(description = "The same as before if the conversation goes on") UUID conversationId) {

		@Override
		public String toString() {
			return "PatientTokenResponse[***]";
		}

	}

}
