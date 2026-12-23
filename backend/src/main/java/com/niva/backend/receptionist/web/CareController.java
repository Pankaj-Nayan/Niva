package com.niva.backend.receptionist.web;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.niva.backend.audit.AccessTrail;
import com.niva.backend.audit.AccessedRecord;
import com.niva.backend.receptionist.application.CareQueue;
import com.niva.backend.receptionist.application.CareQueue.Carer;
import com.niva.backend.receptionist.domain.CareCase;
import com.niva.backend.receptionist.domain.CareCaseEvent;
import com.niva.backend.receptionist.domain.CareCaseState;
import com.niva.backend.receptionist.domain.CareOutcome;
import com.niva.backend.receptionist.domain.ReceptionistSession;
import com.niva.backend.receptionist.domain.SessionChannel;
import com.niva.backend.receptionist.domain.Urgency;
import com.niva.backend.shared.i18n.Language;
import com.niva.backend.shared.privacy.PersonalData;
import com.niva.backend.shared.security.Access;
import com.niva.backend.shared.security.CurrentUser;
import com.niva.backend.shared.security.Role;
import com.niva.backend.shared.web.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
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
import org.springframework.web.bind.annotation.RestController;

/** The care queue: urgent conversations as cases, their history, and who is on duty. */
@RestController
@RequestMapping("/api/v1/care")
@PreAuthorize(Access.URGENT_CARE)
@Tag(name = "Care queue")
class CareController {

	private final CareQueue queue;

	private final AccessTrail trail;

	CareController(CareQueue queue, AccessTrail trail) {
		this.queue = queue;
		this.trail = trail;
	}

	@Operation(summary = "List open cases", description = "Escalated first, then waiting, then taken; the most "
			+ "urgent and the oldest first. At most 100.")
	@GetMapping("/cases")
	List<CaseResponse> openCases() {
		List<CareCase> found = this.queue.open();
		return responses(found);
	}

	@Operation(summary = "List resolved cases", description = "The latest first.")
	@GetMapping("/cases/resolved")
	PageResponse<CaseResponse> resolvedCases(@RequestParam(defaultValue = "0") @Min(0) int page,
			@RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
		Page<CareCase> found = this.queue
			.resolved(PageRequest.of(page, size, Sort.by("resolvedAt", "id").descending()));
		Map<UUID, CaseResponse> byId = new java.util.HashMap<>();
		responses(found.getContent()).forEach(response -> byId.put(response.id(), response));
		return PageResponse.of(found, careCase -> byId.get(careCase.getId()));
	}

	@Operation(summary = "Get a case with its history", description = "Who took it over, handed it on and "
			+ "resolved it, and when.")
	@GetMapping("/cases/{id}")
	CaseDetailsResponse getCase(@PathVariable UUID id) {
		CareCase careCase = this.queue.get(id);
		List<CareCaseEvent> history = this.queue.history(id);
		Set<UUID> people = new HashSet<>();
		history.forEach(event -> {
			addIfPresent(people, event.getActorId());
			addIfPresent(people, event.getToUser());
		});
		Map<UUID, String> names = this.queue.namesOf(people);
		this.trail.viewed(AccessedRecord.conversation(careCase.getSessionId()));
		return new CaseDetailsResponse(responses(List.of(careCase)).getFirst(),
				history.stream().map(event -> EventResponse.from(event, names)).toList(), careCase.getOutcomeNote());
	}

	@Operation(summary = "Take the case", description = "The assistant stops answering. 409 if somebody else has it.")
	@PostMapping("/cases/{id}/take")
	CaseResponse take(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
		return responses(List.of(this.queue.take(id, CurrentUser.from(jwt).id()))).getFirst();
	}

	@Operation(summary = "Hand the case to a colleague", description = "By the member of staff who has it, or a "
			+ "hospital admin.")
	@PostMapping("/cases/{id}/hand-over")
	CaseResponse handOver(@PathVariable UUID id, @Valid @RequestBody HandOverRequest request,
			@AuthenticationPrincipal Jwt jwt) {
		CurrentUser user = CurrentUser.from(jwt);
		return responses(
				List.of(this.queue.handOver(id, user.id(), user.hasRole(Role.HOSPITAL_ADMIN), request.userId())))
			.getFirst();
	}

	@Operation(summary = "Resolve the case", description = "Only staff clear a case. Ends a conversation that "
			+ "waits for staff.")
	@PostMapping("/cases/{id}/resolve")
	CaseResponse resolve(@PathVariable UUID id, @Valid @RequestBody ResolveRequest request,
			@AuthenticationPrincipal Jwt jwt) {
		return responses(
				List.of(this.queue.resolve(id, CurrentUser.from(jwt).id(), request.outcome(), request.note())))
			.getFirst();
	}

	@Operation(summary = "List colleagues who can take cases", description = "With who is on duty.")
	@GetMapping("/carers")
	List<Carer> carers() {
		return this.queue.carers();
	}

	@Operation(summary = "Go on or off duty for urgent cases")
	@PutMapping("/duty")
	List<Carer> duty(@Valid @RequestBody DutyRequest request, @AuthenticationPrincipal Jwt jwt) {
		this.queue.setOnDuty(CurrentUser.from(jwt).id(), request.onDuty());
		return this.queue.carers();
	}

	private List<CaseResponse> responses(List<CareCase> found) {
		Set<UUID> people = new HashSet<>();
		found.forEach(careCase -> {
			addIfPresent(people, careCase.getAssignedTo());
			addIfPresent(people, careCase.getResolvedBy());
		});
		Map<UUID, String> names = this.queue.namesOf(people);
		return found.stream().map(careCase -> CaseResponse.from(careCase, this.queue.session(careCase), names)).toList();
	}

	private static void addIfPresent(Set<UUID> ids, UUID id) {
		if (id != null) {
			ids.add(id);
		}
	}

	record CaseResponse(UUID id, UUID sessionId, CareCaseState state, Urgency urgency,
			@Schema(description = "English names of the warning signs, never the caller's words") List<String> signs,
			SessionChannel channel, Language language, Instant openedAt,
			@Schema(description = "Escalated if nobody has taken it by then") Instant dueAt, UUID assignedTo,
			String assignedToName, Instant assignedAt, UUID resolvedBy, String resolvedByName, Instant resolvedAt,
			CareOutcome outcome) {

		static CaseResponse from(CareCase careCase, ReceptionistSession session, Map<UUID, String> names) {
			return new CaseResponse(careCase.getId(), careCase.getSessionId(), careCase.getState(),
					careCase.getUrgency(), session.urgencySignList(), session.getChannel(), session.getLanguage(),
					careCase.getOpenedAt(), careCase.getDueAt(), careCase.getAssignedTo(),
					names.get(careCase.getAssignedTo()), careCase.getAssignedAt(), careCase.getResolvedBy(),
					names.get(careCase.getResolvedBy()), careCase.getResolvedAt(), careCase.getOutcome());
		}

	}

	record EventResponse(CareCaseEvent.Type type, @Schema(description = "Null: the system") UUID actorId,
			String actorName, UUID toUser, String toUserName, Urgency urgency, Instant at) {

		static EventResponse from(CareCaseEvent event, Map<UUID, String> names) {
			return new EventResponse(event.getType(), event.getActorId(), names.get(event.getActorId()),
					event.getToUser(), names.get(event.getToUser()), event.getUrgency(), event.getAt());
		}

	}

	record CaseDetailsResponse(CaseResponse careCase, List<EventResponse> history,
			@Schema(description = "What staff noted when resolving it") @PersonalData String outcomeNote) {

		@Override
		public String toString() {
			return "CaseDetailsResponse[***]";
		}

	}

	record HandOverRequest(@NotNull UUID userId) {
	}

	record ResolveRequest(@NotNull CareOutcome outcome,
			@Schema(description = "Optional, without clinical findings") @PersonalData @Size(max = 500) String note) {

		@Override
		public String toString() {
			return "ResolveRequest[outcome=" + this.outcome + "]";
		}

	}

	record DutyRequest(@NotNull Boolean onDuty) {
	}

}
