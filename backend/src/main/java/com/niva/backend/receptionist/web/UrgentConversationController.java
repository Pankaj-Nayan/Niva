package com.niva.backend.receptionist.web;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import com.niva.backend.audit.AccessTrail;
import com.niva.backend.audit.AccessedRecord;
import com.niva.backend.receptionist.application.ReceptionistChat;
import com.niva.backend.receptionist.application.UrgentAlerts;
import com.niva.backend.receptionist.domain.ReceptionistSession;
import com.niva.backend.receptionist.web.ReceptionistController.SessionDetailsResponse;
import com.niva.backend.receptionist.web.ReceptionistController.SessionResponse;
import com.niva.backend.shared.security.Access;
import com.niva.backend.shared.security.CurrentUser;
import com.niva.backend.shared.tenancy.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** Conversations with the AI receptionist that sound urgent, for the staff who take them over. */
@RestController
@RequestMapping("/api/v1/receptionist/urgent")
@PreAuthorize(Access.URGENT_CARE)
@Tag(name = "AI receptionist")
class UrgentConversationController {

	private static final int LIMIT = 50;

	private final ReceptionistChat chat;

	private final UrgentAlerts alerts;

	private final AccessTrail trail;

	private final Clock clock;

	UrgentConversationController(ReceptionistChat chat, UrgentAlerts alerts, AccessTrail trail, Clock clock) {
		this.chat = chat;
		this.alerts = alerts;
		this.trail = trail;
		this.clock = clock;
	}

	@Operation(summary = "List open urgent conversations", description = "HIGH first, then the longest waiting. "
			+ "At most 50.")
	@GetMapping
	List<SessionResponse> listUrgent() {
		List<ReceptionistSession> found = this.chat.urgent(LIMIT);
		this.trail.viewed(found.stream()
			.filter(session -> session.getVerifiedPhone() != null)
			.map(session -> AccessedRecord.conversation(session.getId()))
			.toList());
		return found.stream().map(SessionResponse::from).toList();
	}

	// Left out of the API description: its generated types can't read a stream. See ADR-0022.
	@Operation(hidden = true, summary = "Hear about urgent conversations as they happen",
			description = "Server-sent events. \"urgent\" names a conversation that became more urgent, was taken "
					+ "over or ended; load it to see more. Ends when the access token expires: open it again then.")
	@GetMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	SseEmitter streamUrgent(@AuthenticationPrincipal Jwt jwt) {
		return this.alerts.open(TenantContext.requireHospitalId(), jwt.getExpiresAt(), this.clock.instant());
	}

	@Operation(summary = "Get an urgent conversation with its summary and transcript")
	@GetMapping("/{id}")
	SessionDetailsResponse getUrgent(@PathVariable UUID id) {
		ReceptionistSession session = this.chat.get(id);
		this.trail.viewed(AccessedRecord.conversation(id));
		return SessionDetailsResponse.of(session, this.chat);
	}

	@Operation(summary = "Take the conversation over from the assistant",
			description = "The assistant stops answering. 409 if somebody else took it over or it has ended.")
	@PostMapping("/{id}/take-over")
	SessionResponse takeOver(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
		ReceptionistSession session = this.chat.takeOver(id, CurrentUser.from(jwt).id());
		this.trail.viewed(AccessedRecord.conversation(id));
		return SessionResponse.from(session);
	}

	@Operation(summary = "Mark the conversation as dealt with", description = "Ends it.")
	@PostMapping("/{id}/end")
	SessionResponse endUrgent(@PathVariable UUID id) {
		ReceptionistSession session = this.chat.end(id);
		this.trail.viewed(AccessedRecord.conversation(id));
		return SessionResponse.from(session);
	}

}
