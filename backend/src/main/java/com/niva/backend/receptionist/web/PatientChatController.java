package com.niva.backend.receptionist.web;

import java.util.List;
import java.util.UUID;

import com.niva.backend.hospital.HospitalInfo;
import com.niva.backend.receptionist.DemoPatients.DemoPatient;
import com.niva.backend.receptionist.DemoPatients.Story;
import com.niva.backend.receptionist.application.DemoSignIn;
import com.niva.backend.receptionist.application.PatientDevices.SignedIn;
import com.niva.backend.receptionist.application.PatientVerification;
import com.niva.backend.receptionist.application.ReceptionistChat;
import com.niva.backend.receptionist.application.ReceptionistChat.ChatTurn;
import com.niva.backend.receptionist.application.ReceptionistChat.PatientConversation;
import com.niva.backend.receptionist.application.VoiceCalls;
import com.niva.backend.receptionist.domain.Consent;
import com.niva.backend.receptionist.domain.MessageAuthor;
import com.niva.backend.receptionist.domain.MessageSource;
import com.niva.backend.receptionist.domain.SessionStatus;
import com.niva.backend.receptionist.domain.Urgency;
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

import org.springframework.http.HttpHeaders;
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

	private final PatientDeviceCookies cookies;

	private final VoiceCalls calls;

	private final DemoSignIn demo;

	PatientChatController(PatientVerification verification, ReceptionistChat chat, PatientDeviceCookies cookies,
			VoiceCalls calls, DemoSignIn demo) {
		this.verification = verification;
		this.chat = chat;
		this.cookies = cookies;
		this.calls = calls;
		this.demo = demo;
	}

	@Operation(summary = "Name and language of a hospital that offers the chat", description = "404 if it doesn't.")
	@SecurityRequirements
	@GetMapping(PUBLIC)
	PublicHospitalResponse hospital(@PathVariable String slug, HttpServletRequest http) {
		HospitalInfo hospital = this.verification.hospital(slug, http.getRemoteAddr());
		return new PublicHospitalResponse(hospital.name(), hospital.language(), this.verification.countryCodes(),
				this.demo.offeredAt(hospital).stream().map(DemoPatientChoice::from).toList());
	}

	@Operation(summary = "Send a code by SMS", description = "Rate limited per number, client and hospital. The answer "
			+ "doesn't tell whether the number belongs to a patient.")
	@SecurityRequirements
	@PostMapping(PUBLIC + "/verifications")
	@ResponseStatus(HttpStatus.ACCEPTED)
	VerificationResponse sendCode(@PathVariable String slug, @Valid @RequestBody SendCodeRequest request,
			HttpServletRequest http) {
		UUID id = this.verification.start(slug, request.phone(), request.language(), http.getRemoteAddr());
		return new VerificationResponse(id, this.verification.codeCooldown().toSeconds());
	}

	@Operation(summary = "Exchange the code for a chat token", description = "Works once. After 5 wrong codes a new one is needed. "
			+ "With remember, the answer also sets a cookie that keeps the patient signed in, see /session/resume.")
	@SecurityRequirements
	@PostMapping(PUBLIC + "/verifications/{id}/confirm")
	ResponseEntity<PatientDeviceCookies.PatientTokenResponse> confirm(@PathVariable String slug, @PathVariable UUID id,
			@Valid @RequestBody ConfirmCodeRequest request, HttpServletRequest http) {
		String deviceName = Boolean.TRUE.equals(request.remember()) ? DeviceName.of(http.getHeader(HttpHeaders.USER_AGENT)) : null;
		SignedIn signedIn = this.verification.confirm(slug, id, request.code(), deviceName, http.getRemoteAddr());
		return this.cookies.respond(slug, signedIn);
	}

	@Operation(summary = "Agree to the AI assistant", description = "Needed before the first message. Repeating it "
			+ "changes nothing. 400 if the notice has changed since it was read.")
	@PostMapping("/api/v1/patient-chat/consent")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void agree(@Valid @RequestBody ConsentRequest request, @AuthenticationPrincipal Jwt jwt) {
		this.chat.agree(sessionId(jwt), request.noticeVersion());
	}

	@Operation(summary = "Read my conversation again", description = "After coming back to the page. Without messages if "
			+ "the hospital doesn't keep transcripts.")
	@GetMapping("/api/v1/patient-chat/conversation")
	ConversationResponse conversation(@AuthenticationPrincipal Jwt jwt) {
		return ConversationResponse.from(this.chat.conversationOfPatient(sessionId(jwt)), this.calls.offered());
	}

	@Operation(summary = "Send a message and get the answer", description = "Needs a patient token; user tokens are "
			+ "rejected. 409 before the patient agreed to the assistant, once the conversation has ended or was handed over to staff.")
	@PostMapping("/api/v1/patient-chat/messages")
	PatientChatResponse send(@Valid @RequestBody PatientMessageRequest request, @AuthenticationPrincipal Jwt jwt) {
		return PatientChatResponse.from(this.chat.sendFromPatient(sessionId(jwt), request.message()));
	}

	@Operation(summary = "Start a voice call with the assistant", description = "The call continues this conversation: "
			+ "what is said is answered and kept like chat messages, the audio is not stored. Join the room at url with "
			+ "token within 5 minutes. 503 if calls are not set up or no line is free, 409 before the patient agreed to "
			+ "the assistant, during another call, once the conversation has ended or was handed over to staff.")
	@PostMapping("/api/v1/patient-chat/calls")
	CallResponse startCall(@AuthenticationPrincipal Jwt jwt) {
		return CallResponse.from(this.calls.start(sessionId(jwt)));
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

	record PublicHospitalResponse(String name, Language language,
			@Schema(description = "Where codes can be sent, such as +91") List<String> countryCodes,
			@Schema(description = "Made-up patients to try the pages as, see /session/demo. Always empty except in a "
					+ "demo installation") List<DemoPatientChoice> demoPatients) {
	}

	record DemoPatientChoice(String id, String name,
			@Schema(description = "The hospital writes to them in it") Language language,
			@Schema(description = "What there is to see") Story story) {

		static DemoPatientChoice from(DemoPatient patient) {
			return new DemoPatientChoice(patient.id(), patient.name(), patient.language(), patient.story());
		}

	}

	record SendCodeRequest(@PersonalData @NotBlank @Size(max = 30) String phone,
			@Schema(description = "Of the SMS and the conversation") @NotNull Language language) {

		@Override
		public String toString() {
			return "SendCodeRequest[***]";
		}

	}

	record VerificationResponse(UUID id,
			@Schema(description = "Seconds until another code can be requested") long resendAfter) {
	}

	record ConfirmCodeRequest(@NotNull @Pattern(regexp = "[0-9]{6}", message = "must be 6 digits") String code,
			@Schema(description = "Stay signed in on this device") Boolean remember) {

		@Override
		public String toString() {
			return "ConfirmCodeRequest[***]";
		}

	}

	record ConversationResponse(Language language, SessionStatus status,
			@Schema(description = "To the assistant") boolean agreed, List<ConversationMessage> messages,
			@Schema(description = "The patient can talk with the assistant in a voice call") boolean calls) {

		static ConversationResponse from(PatientConversation conversation, boolean calls) {
			return new ConversationResponse(conversation.language(), conversation.status(), conversation.agreed(),
					conversation.messages()
						.stream()
						.map(message -> new ConversationMessage(message.getAuthor(), message.getContent(),
								message.getSource()))
						.toList(),
					calls);
		}

	}

	record CallResponse(@Schema(description = "Of the call server (LiveKit)") String url,
			@Schema(description = "Lets this patient into the call") String token,
			@Schema(description = "No speech provider is set: type, the voice is a tone") boolean simulatedSpeech,
			@Schema(description = "The call ends after so long") long maxSeconds) {

		static CallResponse from(VoiceCalls.CallStart call) {
			return new CallResponse(call.url(), call.token(), call.simulatedSpeech(), call.maxSeconds());
		}

		@Override
		public String toString() {
			return "CallResponse[url=" + this.url + "]";
		}

	}

	record ConversationMessage(MessageAuthor author, @PersonalData String content, MessageSource source) {

		@Override
		public String toString() {
			return "ConversationMessage[***]";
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
					"EMERGENCY".equals(turn.intent()) || turn.urgency() == Urgency.HIGH, turn.source());
		}

		@Override
		public String toString() {
			return "PatientChatResponse[status=" + this.status + "]";
		}

	}

}
