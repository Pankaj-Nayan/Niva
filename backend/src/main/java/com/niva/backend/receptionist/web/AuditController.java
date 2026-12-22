package com.niva.backend.receptionist.web;

import java.time.Instant;
import java.util.UUID;

import com.niva.backend.receptionist.domain.AiAuditEntry;
import com.niva.backend.receptionist.domain.AiAuditRepository;
import com.niva.backend.receptionist.domain.ToolOutcome;
import com.niva.backend.shared.security.Access;
import com.niva.backend.shared.web.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/receptionist/audit")
@PreAuthorize(Access.HOSPITAL_ADMIN)
@Tag(name = "AI receptionist")
class AuditController {

	private final AiAuditRepository audit;

	AuditController(AiAuditRepository audit) {
		this.audit = audit;
	}

	@Operation(summary = "What the AI receptionist did", description = "Newest first. Hospital admins only.")
	@GetMapping
	PageResponse<AuditResponse> list(@RequestParam(required = false) UUID sessionId,
			@RequestParam(defaultValue = "0") @Min(0) int page,
			@RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
		return PageResponse.of(
				this.audit.search(sessionId, PageRequest.of(page, size, Sort.by("createdAt", "id").descending())),
				AuditResponse::from);
	}

	record AuditResponse(UUID id, String principal, UUID sessionId, String tool,
			@Schema(description = "JSON; names and phone numbers are masked") String arguments, ToolOutcome outcome,
			String result, String correlationId, long durationMs, Instant createdAt) {

		static AuditResponse from(AiAuditEntry entry) {
			return new AuditResponse(entry.getId(), entry.getPrincipal(), entry.getSessionId(), entry.getTool(),
					entry.getArguments(), entry.getOutcome(), entry.getResult(), entry.getCorrelationId(),
					entry.getDurationMs(), entry.getCreatedAt());
		}

	}

}
