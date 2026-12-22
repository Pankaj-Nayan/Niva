package com.niva.backend.receptionist.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;

import com.niva.backend.hospital.HospitalDirectory;
import com.niva.backend.receptionist.domain.AiAuditEntry;
import com.niva.backend.receptionist.domain.AiAuditRepository;
import com.niva.backend.receptionist.domain.ToolOutcome;
import com.niva.backend.shared.ratelimit.RateLimiter;
import com.niva.backend.shared.tenancy.TenantContext;
import com.niva.backend.shared.web.ApiException;
import com.niva.backend.shared.web.CorrelationIdFilter;
import com.niva.backend.shared.web.InvalidRequestException;
import com.niva.backend.shared.web.TooManyRequestsException;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.stereotype.Component;

/**
 * The gate every tool call passes: rate limit, hospital status, and an audit entry whatever the
 * outcome. Must not run in a transaction, or a rolled-back tool call would take its audit entry
 * along.
 */
@Component
public class AuditedTools {

	private static final int MAX_RESULT_LENGTH = 500;

	private final AiAuditRepository audit;

	private final HospitalDirectory hospitals;

	private final RateLimiter rateLimiter;

	private final ReceptionistProperties properties;

	private final JsonMapper jsonMapper;

	private final Clock clock;

	AuditedTools(AiAuditRepository audit, HospitalDirectory hospitals, RateLimiter rateLimiter,
			ReceptionistProperties properties, JsonMapper jsonMapper, Clock clock) {
		this.audit = audit;
		this.hospitals = hospitals;
		this.rateLimiter = rateLimiter;
		this.properties = properties;
		this.jsonMapper = jsonMapper;
		this.clock = clock;
	}

	/**
	 * @param arguments logged as given: mask personal data first
	 * @param summary describes the result for the log, without personal data
	 */
	<T> T call(ToolCaller caller, String tool, Map<String, ?> arguments, Supplier<T> action,
			Function<T, String> summary) {
		UUID hospitalId = TenantContext.requireHospitalId();
		if (!this.rateLimiter.tryAcquire("ai-tools:" + hospitalId, this.properties.toolCallsPerMinute(),
				Duration.ofMinutes(1))) {
			throw new TooManyRequestsException();
		}
		Instant started = this.clock.instant();
		try {
			if (!this.hospitals.isActive(hospitalId)) {
				throw new InvalidRequestException("The hospital is suspended");
			}
			T result = action.get();
			record(caller, tool, arguments, ToolOutcome.SUCCESS, summary.apply(result), started);
			return result;
		}
		catch (ApiException ex) {
			record(caller, tool, arguments, ToolOutcome.REJECTED, ex.getMessage(), started);
			throw ex;
		}
		catch (RuntimeException ex) {
			record(caller, tool, arguments, ToolOutcome.ERROR, ex.getClass().getSimpleName(), started);
			throw ex;
		}
	}

	private void record(ToolCaller caller, String tool, Map<String, ?> arguments, ToolOutcome outcome, String result,
			Instant started) {
		this.audit.save(AiAuditEntry.builder()
			.id(UUID.randomUUID())
			.principal(caller.principal())
			.sessionId(caller.sessionId())
			.tool(tool)
			.arguments(this.jsonMapper.writeValueAsString(arguments))
			.outcome(outcome)
			.result((result.length() > MAX_RESULT_LENGTH) ? result.substring(0, MAX_RESULT_LENGTH) : result)
			.correlationId(CorrelationIdFilter.current())
			.durationMs(Duration.between(started, this.clock.instant()).toMillis())
			.createdAt(started)
			.build());
	}

	/** The verified service token's subject and conversation. */
	public record ToolCaller(String principal, UUID sessionId) {
	}

}
