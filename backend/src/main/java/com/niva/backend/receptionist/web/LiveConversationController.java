package com.niva.backend.receptionist.web;

import java.time.Clock;
import java.util.List;

import com.niva.backend.audit.AccessTrail;
import com.niva.backend.audit.AccessedRecord;
import com.niva.backend.receptionist.application.LiveConversations;
import com.niva.backend.receptionist.application.ReceptionistChat;
import com.niva.backend.receptionist.domain.ReceptionistSession;
import com.niva.backend.receptionist.web.ReceptionistController.SessionResponse;
import com.niva.backend.shared.security.Access;
import com.niva.backend.shared.tenancy.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Conversations with the assistant as they go on, on every channel, for the front desk. The transcript and taking
 * over use the endpoints of a conversation.
 */
@RestController
@RequestMapping("/api/v1/receptionist/live")
@PreAuthorize(Access.FRONT_DESK)
@Tag(name = "AI receptionist")
class LiveConversationController {

	private static final int LIMIT = 50;

	private final ReceptionistChat chat;

	private final LiveConversations live;

	private final AccessTrail trail;

	private final Clock clock;

	LiveConversationController(ReceptionistChat chat, LiveConversations live, AccessTrail trail, Clock clock) {
		this.chat = chat;
		this.live = live;
		this.trail = trail;
		this.clock = clock;
	}

	@Operation(summary = "List conversations going on now",
			description = "Not ended and with a message within the idle time of a conversation; the latest first. "
					+ "At most 50.")
	@GetMapping
	List<SessionResponse> listOngoing() {
		List<ReceptionistSession> found = this.chat.ongoing(LIMIT);
		this.trail.viewed(found.stream()
			.filter(session -> session.getVerifiedPhone() != null)
			.map(session -> AccessedRecord.conversation(session.getId()))
			.toList());
		return found.stream().map(SessionResponse::from).toList();
	}

	// Left out of the API description: its generated types can't read a stream. See ADR-0022.
	@Operation(hidden = true, summary = "Hear about conversations as they go on",
			description = "Server-sent events. \"activity\" names a conversation that got a message, was taken over "
					+ "or ended; load it to see more. Ends when the access token expires: open it again then.")
	@GetMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	SseEmitter streamLive(@AuthenticationPrincipal Jwt jwt) {
		return this.live.open(TenantContext.requireHospitalId(), jwt.getExpiresAt(), this.clock.instant());
	}

}
