package com.niva.backend.receptionist.web;

import java.util.UUID;

import com.niva.backend.hospital.HospitalInfo;
import com.niva.backend.receptionist.application.PatientVerification;
import com.niva.backend.receptionist.application.PatientVerification.PatientAccess;
import com.niva.backend.receptionist.application.ReceptionistChat;
import com.niva.backend.receptionist.application.ReceptionistChat.ChatTurn;
import com.niva.backend.receptionist.domain.Consent;
import com.niva.backend.receptionist.domain.MessageSource;
import com.niva.backend.receptionist.domain.SessionStatus;
import com.niva.backend.shared.i18n.Language;
import com.niva.backend.shared.privacy.PersonalData;
import com.niva.backend.shared.security.ServiceTokens;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** {@code /patient-chat} is guarded by its own security filter chain, see {@code SecurityConfig}. */
@RestController
@Tag(name = "Patient chat", description = "The chat on a hospital's website. A visitor verifies a phone number with a "
		+ "code and gets a token for one conversation, which can only touch that patient's own appointments.")
class PatientChatController {

	private static final String PUBLIC = "/api/v1/public/hospitals/{slug}";

	private final PatientVerification verification;

	private final ReceptionistChat chat;

	PatientChatController(PatientVerification verification, ReceptionistChat chat) {
		this.verification = verification;
		this.chat = chat;
	}

	@Operation(summary = "Name and language of a hospital that offers the chat", description = "404 if it doesn't.")
	@SecurityRequirements
	@GetMapping(PUBLIC)
	PublicHospitalResponse hospital(@PathVariable String slug, HttpServletRequest http) {
		HospitalInfo hospital = this.verification.hospital(slug, http.getRemoteAddr());
		return new PublicHospitalResponse(hospital.name(), hospital.language());
	}

	@Operation(summary = "Send a code by SMS", description = "Rate limited per number, client and hospital. The answer "
			+ "doesn't tell whether the number belongs to a patient.")
	@SecurityRequirements
	@PostMapping(PUBLIC + "/verifications")
	@ResponseStatus(HttpStatus.ACCEPTED)
	VerificationResponse sendCode(@PathVariable String slug, @Valid @RequestBody SendCodeRequest request,
			HttpServletRequest http) {
		return new VerificationResponse(
				this.verification.start(slug, request.phone(), request.language(), http.getRemoteAddr()));
	}

	@Operation(summary = "Exchange the code for a chat token", description = "Works once. After 5 wrong codes a new one is needed.")
	@SecurityRequirements
	@PostMapping(PUBLIC + "/verifications/{id}/confirm")
	ResponseEntity<PatientTokenResponse> confirm(@PathVariable String slug, @PathVariable UUID id,
			@Valid @RequestBody ConfirmCodeRequest request, HttpServletRequest http) {
		PatientAccess access = this.verification.confirm(slug, id, request.code(), http.getRemoteAddr());
		return ResponseEntity.ok()
			.cacheControl(CacheControl.noStore())
			.body(new PatientTokenResponse(access.token(), access.validFor().toSeconds()));
	}

	@Operation(summary = "Agree to the AI assistant", description = "Needed before the first message. Repeating it "
			+ "changes nothing. 400 if the notice has changed since it was read.")
	@PostMapping("/api/v1/patient-chat/consent")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void agree(@Valid @RequestBody ConsentRequest request, @AuthenticationPrincipal Jwt jwt) {
		this.chat.agree(sessionId(jwt), request.noticeVersion());
	}

	@Operation(summary = "Send a message and get the answer", description = "Needs a patient token; user tokens are "
			+ "rejected. 409 before the patient agreed to the assistant, once the conversation has ended or was handed over to staff.")
	@PostMapping("/api/v1/patient-chat/messages")
	PatientChatResponse send(@Valid @RequestBody PatientMessageRequest request, @AuthenticationPrincipal Jwt jwt) {
		return PatientChatResponse.from(this.chat.sendFromPatient(sessionId(jwt), request.message()));
	}

	@Operation(summary = "End the conversation")
	@PostMapping("/api/v1/patient-chat/end")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void end(@AuthenticationPrincipal Jwt jwt) {
		this.chat.endByPatient(sessionId(jwt));
	}

	private static UUID sessionId(Jwt jwt) {
		return UUID.fromString(jwt.getClaimAsString(ServiceTokens.SESSION_ID));
	}

	record PublicHospitalResponse(String name, Language language) {
	}

	record SendCodeRequest(@PersonalData @NotBlank @Size(max = 30) String phone,
			@Schema(description = "Of the SMS and the conversation") @NotNull Language language) {

		@Override
		public String toString() {
			return "SendCodeRequest[***]";
		}

	}

	record VerificationResponse(UUID id) {
	}

	record ConfirmCodeRequest(@NotNull @Pattern(regexp = "[0-9]{6}", message = "must be 6 digits") String code) {

		@Override
		public String toString() {
			return "ConfirmCodeRequest[***]";
		}

	}

	record PatientTokenResponse(String token, @Schema(description = "Seconds") long expiresIn) {

		@Override
		public String toString() {
			return "PatientTokenResponse[***]";
		}

	}

	record ConsentRequest(
			@Schema(description = "Of the notice the patient has read", example = Consent.CURRENT_NOTICE) @NotBlank @Size(
					max = 20) String noticeVersion) {
	}

	record PatientMessageRequest(@PersonalData @NotBlank @Size(max = 1000) String message) {

		@Override
		public String toString() {
			return "PatientMessageRequest[***]";
		}

	}

	record PatientChatResponse(@PersonalData String reply,
			@Schema(description = "The assistant asked for a yes or no") boolean awaitingConfirmation,
			@Schema(description = "HANDOFF: staff will call back") SessionStatus status,
			@Schema(description = "The message sounded like an emergency: show the emergency number") boolean emergency,
			@Schema(description = "Approved document the answer comes from; null if it needs none") MessageSource source) {

		static PatientChatResponse from(ChatTurn turn) {
			return new PatientChatResponse(turn.reply(), turn.awaitingConfirmation(), turn.status(),
					"EMERGENCY".equals(turn.intent()), turn.source());
		}

		@Override
		public String toString() {
			return "PatientChatResponse[status=" + this.status + "]";
		}

	}

}
