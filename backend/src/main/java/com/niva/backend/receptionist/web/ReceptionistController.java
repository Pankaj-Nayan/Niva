package com.niva.backend.receptionist.web;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.niva.backend.audit.AccessTrail;
import com.niva.backend.audit.AccessedRecord;
import com.niva.backend.receptionist.application.ReceptionistChat;
import com.niva.backend.receptionist.application.ReceptionistChat.ChatTurn;
import com.niva.backend.receptionist.domain.Consent;
import com.niva.backend.receptionist.domain.MessageAuthor;
import com.niva.backend.receptionist.domain.MessageSource;
import com.niva.backend.receptionist.domain.ReceptionistMessage;
import com.niva.backend.receptionist.domain.ReceptionistSession;
import com.niva.backend.receptionist.domain.ReceptionistSettings;
import com.niva.backend.receptionist.domain.SessionChannel;
import com.niva.backend.receptionist.domain.SessionMedium;
import com.niva.backend.receptionist.domain.SessionStatus;
import com.niva.backend.receptionist.domain.Urgency;
import com.niva.backend.shared.i18n.Language;
import com.niva.backend.shared.privacy.Masks;
import com.niva.backend.shared.privacy.PersonalData;
import com.niva.backend.shared.security.Access;
import com.niva.backend.shared.security.CurrentUser;
import com.niva.backend.shared.web.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/receptionist")
@PreAuthorize(Access.FRONT_DESK)
@Tag(name = "AI receptionist")
class ReceptionistController {

	private final ReceptionistChat chat;

	private final AccessTrail trail;

	ReceptionistController(ReceptionistChat chat, AccessTrail trail) {
		this.chat = chat;
		this.trail = trail;
	}

	@Operation(summary = "Start a conversation", description = "409 if switched off for the hospital.")
	@PostMapping("/sessions")
	@ResponseStatus(HttpStatus.CREATED)
	SessionResponse start(@Valid @RequestBody StartSessionRequest request, @AuthenticationPrincipal Jwt jwt) {
		return SessionResponse.from(this.chat.start(CurrentUser.from(jwt).id(), request.language()));
	}

	@Operation(summary = "Send a message and get the answer", description = "Can take many seconds. After a 503 the "
			+ "same message can be sent again. 409 once the conversation has ended or was handed over to staff.")
	@PostMapping("/sessions/{id}/messages")
	ChatResponse send(@PathVariable UUID id, @Valid @RequestBody ChatMessageRequest request,
			@AuthenticationPrincipal Jwt jwt) {
		return ChatResponse.from(this.chat.send(CurrentUser.from(jwt).id(), id, request.message()));
	}

	@Operation(summary = "List conversations", description = "Latest activity first. HANDOFF waits for staff.")
	@GetMapping("/sessions")
	PageResponse<SessionResponse> list(@RequestParam(required = false) SessionStatus status,
			@RequestParam(defaultValue = "0") @Min(0) int page,
			@RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
		Page<ReceptionistSession> found = this.chat.list(status,
				PageRequest.of(page, size, Sort.by("lastActivityAt", "id").descending()));
		this.trail.viewed(found.stream()
			.filter(session -> session.getVerifiedPhone() != null) // the others show nothing about a patient here
			.map(session -> AccessedRecord.conversation(session.getId()))
			.toList());
		return PageResponse.of(found, SessionResponse::from);
	}

	@Operation(summary = "Get a conversation with its transcript",
			description = "The transcript is empty once the retention period is over.")
	@GetMapping("/sessions/{id}")
	SessionDetailsResponse get(@PathVariable UUID id) {
		ReceptionistSession session = this.chat.get(id);
		this.trail.viewed(AccessedRecord.conversation(id));
		return SessionDetailsResponse.of(session, this.chat);
	}

	@Operation(summary = "Show the caller's verified number",
			description = "Masked elsewhere. Every reveal is written to the access log with its reason. Also for nurses, "
					+ "who call back urgent callers.")
	@PostMapping("/sessions/{id}/reveal")
	@PreAuthorize(Access.URGENT_CARE)
	RevealedPhone revealCaller(@PathVariable UUID id, @Valid @RequestBody RevealRequest request) {
		ReceptionistSession session = this.chat.get(id);
		this.trail.revealed(AccessedRecord.conversation(id), request.reason());
		return new RevealedPhone(session.getVerifiedPhone());
	}

	@Operation(summary = "End a conversation", description = "Also marks a handed-over conversation as dealt with.")
	@PostMapping("/sessions/{id}/end")
	SessionResponse end(@PathVariable UUID id) {
		ReceptionistSession session = this.chat.end(id);
		this.trail.viewed(AccessedRecord.conversation(id));
		return SessionResponse.from(session);
	}

	@Operation(summary = "Get the hospital's AI receptionist settings")
	@GetMapping("/settings")
	SettingsDto settings() {
		return SettingsDto.from(this.chat.settings());
	}

	@Operation(summary = "Change the settings", description = "A shorter retention period also deletes older "
			+ "transcripts, at the next nightly cleanup.")
	@PutMapping("/settings")
	@PreAuthorize(Access.HOSPITAL_ADMIN)
	SettingsDto updateSettings(@Valid @RequestBody SettingsDto request) {
		return SettingsDto.from(this.chat.updateSettings(request.enabled(), request.widgetEnabled(), request.language(),
				request.transcriptRetentionDays()));
	}

	record StartSessionRequest(@Schema(description = "Default: the hospital's language") Language language,
			@Schema(description = "The caller was told that an AI helps, and agrees. Must be true") @NotNull @AssertTrue(
					message = "ask the caller first") Boolean callerAgreed) {
	}

	record ChatMessageRequest(@PersonalData @NotBlank @Size(max = 1000) String message) {

		@Override
		public String toString() {
			return "ChatMessageRequest[***]";
		}

	}

	record ChatResponse(@PersonalData String reply, String intent,
			@Schema(description = "The assistant asked for a yes or no") boolean awaitingConfirmation,
			SessionStatus status,
			@Schema(description = "Appointment booked, moved or cancelled by this message") UUID changedAppointmentId,
			@Schema(description = "Approved document the answer comes from; null if it needs none") MessageSource source,
			@Schema(description = "Of the whole conversation; only rises. HIGH: staff take over") Urgency urgency) {

		static ChatResponse from(ChatTurn turn) {
			return new ChatResponse(turn.reply(), turn.intent(), turn.awaitingConfirmation(), turn.status(),
					turn.changedAppointmentId(), turn.source(), turn.urgency());
		}

		@Override
		public String toString() {
			return "ChatResponse[status=" + this.status + "]";
		}

	}

	record SessionResponse(UUID id, SessionChannel channel,
			@Schema(description = "Where the patient writes from; WEB for staff conversations") SessionMedium medium,
			@Schema(description = "Verified number of a patient, masked: only the last four digits. Null for staff "
					+ "conversations and on Telegram until the user shares it") @PersonalData String callerPhone,
			Language language, SessionStatus status, String lastIntent,
			String handoffReason, int messageCount, UUID startedBy, Instant startedAt, Instant lastActivityAt,
			Instant endedAt, @Schema(description = "Only rises. HIGH: staff take over") Urgency urgency,
			@Schema(description = "English names of the warning signs, never the caller's words") List<String> urgencySigns,
			Instant urgencyRaisedAt,
			@Schema(description = "The member of staff who answers instead of the assistant") UUID takenOverBy,
			Instant takenOverAt) {

		static SessionResponse from(ReceptionistSession session) {
			return new SessionResponse(session.getId(), session.getChannel(), session.getMedium(),
					Masks.phone(session.getVerifiedPhone()), session.getLanguage(), session.getStatus(),
					session.getLastIntent(), session.getHandoffReason(), session.getMessageCount(),
					session.getStartedBy(), session.getStartedAt(), session.getLastActivityAt(), session.getEndedAt(),
					session.getUrgency(), session.urgencySignList(), session.getUrgencyRaisedAt(),
					session.getTakenOverBy(), session.getTakenOverAt());
		}

		@Override
		public String toString() {
			return "SessionResponse[" + this.id + "]";
		}

	}

	record SessionDetailsResponse(SessionResponse session, List<MessageResponse> messages,
			@Schema(description = "Null if the caller hasn't agreed to the AI") ConsentResponse consent,
			@Schema(description = "For staff, written when urgency rose: the signs, the language and the caller's "
					+ "last messages") @PersonalData String urgencySummary) {

		static SessionDetailsResponse of(ReceptionistSession session, ReceptionistChat chat) {
			UUID id = session.getId();
			return new SessionDetailsResponse(SessionResponse.from(session),
					chat.transcript(id).stream().map(MessageResponse::from).toList(),
					chat.consent(id).map(ConsentResponse::from).orElse(null), session.getUrgencySummary());
		}

		@Override
		public String toString() {
			return "SessionDetailsResponse[***]";
		}

	}

	record ConsentResponse(Instant agreedAt, String noticeVersion,
			@Schema(description = "Staff who asked the caller; null if the patient agreed on the website") UUID recordedBy) {

		static ConsentResponse from(Consent consent) {
			return new ConsentResponse(consent.getAgreedAt(), consent.getNoticeVersion(), consent.getRecordedBy());
		}

	}

	record MessageResponse(MessageAuthor author, @PersonalData String content,
			@Schema(description = "Approved document the answer comes from; null if it needs none") MessageSource source,
			Instant createdAt) {

		static MessageResponse from(ReceptionistMessage message) {
			return new MessageResponse(message.getAuthor(), message.getContent(), message.getSource(),
					message.getCreatedAt());
		}

		@Override
		public String toString() {
			return "MessageResponse[author=" + this.author + "]";
		}

	}

	record SettingsDto(@NotNull Boolean enabled,
			@Schema(description = "Patients can chat on the hospital's website") @NotNull Boolean widgetEnabled, @NotNull Language language,
			@Schema(description = "0 stores no transcripts") @NotNull @Min(0) @Max(365) Integer transcriptRetentionDays) {

		static SettingsDto from(ReceptionistSettings settings) {
			return new SettingsDto(settings.isEnabled(), settings.isWidgetEnabled(), settings.getLanguage(),
					settings.getTranscriptRetentionDays());
		}

	}

}
