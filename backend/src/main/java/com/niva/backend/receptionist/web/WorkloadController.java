package com.niva.backend.receptionist.web;

import com.niva.backend.receptionist.application.Callbacks;
import com.niva.backend.receptionist.application.ReceptionistChat;
import com.niva.backend.receptionist.domain.CallbackStatus;
import com.niva.backend.receptionist.domain.SessionStatus;
import com.niva.backend.shared.security.Access;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The numbers beside the front desk's menu. Only numbers: reading the lists for them would write into the access log
 * that staff viewed conversations which nobody opened.
 */
@RestController
@RequestMapping("/api/v1/receptionist/workload")
@PreAuthorize(Access.FRONT_DESK)
@Tag(name = "AI receptionist")
class WorkloadController {

	private static final int MOST_LIVE = 50;

	private final ReceptionistChat chat;

	private final Callbacks callbacks;

	WorkloadController(ReceptionistChat chat, Callbacks callbacks) {
		this.chat = chat;
		this.callbacks = callbacks;
	}

	@Operation(summary = "Count what waits for the front desk",
			description = "Numbers only, for the menu. Not in the access log, as it shows nothing about a patient.")
	@GetMapping
	WorkloadResponse count() {
		return new WorkloadResponse(this.chat.ongoing(MOST_LIVE).size(),
				this.callbacks.list(CallbackStatus.OPEN, 0, 1).getTotalElements(),
				this.chat.list(SessionStatus.HANDOFF, PageRequest.of(0, 1)).getTotalElements());
	}

	record WorkloadResponse(@Schema(description = "Conversations going on now, at most 50") int live,
			@Schema(description = "Questions that need a call back") long callbacks,
			@Schema(description = "Conversations handed over to staff") long handovers) {
	}

}
