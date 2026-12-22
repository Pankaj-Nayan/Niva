package com.niva.backend.receptionist.web;

import java.time.Instant;
import java.util.UUID;

import com.niva.backend.receptionist.application.Callbacks;
import com.niva.backend.receptionist.domain.Callback;
import com.niva.backend.receptionist.domain.CallbackStatus;
import com.niva.backend.shared.i18n.Language;
import com.niva.backend.shared.privacy.PersonalData;
import com.niva.backend.shared.security.Access;
import com.niva.backend.shared.security.CurrentUser;
import com.niva.backend.shared.web.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/receptionist/callbacks")
@PreAuthorize(Access.FRONT_DESK)
@Tag(name = "AI receptionist")
class CallbackController {

	private final Callbacks callbacks;

	CallbackController(Callbacks callbacks) {
		this.callbacks = callbacks;
	}

	@Operation(summary = "List questions that need a call back",
			description = "The AI receptionist had no approved information to answer them. Open ones oldest first.")
	@GetMapping
	PageResponse<CallbackResponse> list(@RequestParam(defaultValue = "OPEN") CallbackStatus status,
			@RequestParam(defaultValue = "0") @Min(0) int page,
			@RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
		return PageResponse.of(this.callbacks.list(status, page, size), CallbackResponse::from);
	}

	@Operation(summary = "Close a question after calling back", description = "Repeating it changes nothing.")
	@PostMapping("/{id}/close")
	CallbackResponse close(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
		return CallbackResponse.from(this.callbacks.close(id, CurrentUser.from(jwt).id()));
	}

	record CallbackResponse(UUID id, UUID sessionId,
			@Schema(description = "Verified number; null if staff ran the conversation") @PersonalData String phone,
			Language language, @PersonalData String question, CallbackStatus status, Instant createdAt,
			Instant closedAt, UUID closedBy) {

		static CallbackResponse from(Callback callback) {
			return new CallbackResponse(callback.getId(), callback.getSessionId(), callback.getPhone(),
					callback.getLanguage(), callback.getQuestion(), callback.getStatus(), callback.getCreatedAt(),
					callback.getClosedAt(), callback.getClosedBy());
		}

		@Override
		public String toString() {
			return "CallbackResponse[" + this.id + "]";
		}

	}

}
