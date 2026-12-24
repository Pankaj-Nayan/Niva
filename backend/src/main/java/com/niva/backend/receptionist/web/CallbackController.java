package com.niva.backend.receptionist.web;

import java.time.Instant;
import java.util.UUID;

import com.niva.backend.audit.AccessTrail;
import com.niva.backend.audit.AccessedRecord;
import com.niva.backend.receptionist.application.Callbacks;
import com.niva.backend.receptionist.domain.Callback;
import com.niva.backend.receptionist.domain.CallbackStatus;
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
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.data.domain.Page;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/receptionist/callbacks")
@PreAuthorize(Access.FRONT_DESK)
@Tag(name = "AI receptionist")
class CallbackController {

	private final Callbacks callbacks;

	private final AccessTrail trail;

	CallbackController(Callbacks callbacks, AccessTrail trail) {
		this.callbacks = callbacks;
		this.trail = trail;
	}

	@Operation(summary = "List questions that need a call back",
			description = "The AI receptionist had no approved information to answer them. Open ones oldest first.")
	@GetMapping
	PageResponse<CallbackResponse> list(@RequestParam(defaultValue = "OPEN") CallbackStatus status,
			@RequestParam(defaultValue = "0") @Min(0) int page,
			@RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
		Page<Callback> found = this.callbacks.list(status, page, size);
		this.trail.viewed(found.stream().map(callback -> AccessedRecord.conversation(callback.getSessionId())).toList());
		return PageResponse.of(found, CallbackResponse::from);
	}

	@Operation(summary = "Close a question after calling back", description = "Repeating it changes nothing.")
	@PostMapping("/{id}/close")
	CallbackResponse close(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
		Callback callback = this.callbacks.close(id, CurrentUser.from(jwt).id());
		this.trail.viewed(AccessedRecord.conversation(callback.getSessionId()));
		return CallbackResponse.from(callback);
	}

	@Operation(summary = "Show the number to call back",
			description = "Masked elsewhere. Every reveal is written to the access log with its reason.")
	@PostMapping("/{id}/reveal")
	RevealedPhone revealCallbackPhone(@PathVariable UUID id, @Valid @RequestBody RevealRequest request) {
		Callback callback = this.callbacks.get(id);
		this.trail.revealed(AccessedRecord.conversation(callback.getSessionId()), request.reason());
		return new RevealedPhone(callback.getPhone());
	}

	record CallbackResponse(UUID id, UUID sessionId,
			@Schema(description = "Verified number, masked: only the last four digits; null if staff ran the "
					+ "conversation") @PersonalData String phone,
			Language language, @PersonalData String question, CallbackStatus status, Instant createdAt,
			Instant closedAt, UUID closedBy) {

		static CallbackResponse from(Callback callback) {
			return new CallbackResponse(callback.getId(), callback.getSessionId(), Masks.phone(callback.getPhone()),
					callback.getLanguage(), callback.getQuestion(), callback.getStatus(), callback.getCreatedAt(),
					callback.getClosedAt(), callback.getClosedBy());
		}

		@Override
		public String toString() {
			return "CallbackResponse[" + this.id + "]";
		}

	}

}
