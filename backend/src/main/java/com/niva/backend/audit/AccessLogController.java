package com.niva.backend.audit;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.niva.backend.shared.privacy.PersonalData;
import com.niva.backend.shared.security.Access;
import com.niva.backend.shared.web.InvalidRequestException;
import com.niva.backend.shared.web.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/access-log")
@PreAuthorize(Access.HOSPITAL_ADMIN)
@Tag(name = "Access log", description = "Who viewed or changed patient data of the hospital. Entries can't be changed.")
class AccessLogController {

	private static final Duration DEFAULT_PERIOD = Duration.ofDays(30);

	private final AccessEntryRepository entries;

	private final StaffNames staff;

	private final PatientNames patients;

	private final Clock clock;

	AccessLogController(AccessEntryRepository entries, StaffNames staff, PatientNames patients, Clock clock) {
		this.entries = entries;
		this.staff = staff;
		this.patients = patients;
		this.clock = clock;
	}

	@Operation(summary = "Search the access log", description = "Newest first. Without dates, the last 30 days. Viewing "
			+ "the same record repeatedly appears once per person and hour.")
	@GetMapping
	PageResponse<AccessEntryResponse> search(@RequestParam(required = false) UUID patientId,
			@Schema(description = "Account of a staff member, or a conversation") @RequestParam(
					required = false) UUID actorId,
			@RequestParam(required = false) AccessAction action,
			@Schema(description = "Of a REVEALED entry") @RequestParam(required = false) RevealReason reason,
			@RequestParam(required = false) Instant from,
			@Schema(description = "Exclusive") @RequestParam(required = false) Instant to,
			@RequestParam(defaultValue = "0") @Min(0) int page,
			@RequestParam(defaultValue = "50") @Min(1) @Max(100) int size) {
		Instant end = (to != null) ? to : this.clock.instant().plusSeconds(1);
		Instant start = (from != null) ? from : end.minus(DEFAULT_PERIOD);
		if (!start.isBefore(end)) {
			throw new InvalidRequestException("The period must end after it starts");
		}
		Page<AccessEntry> found = this.entries.search(start, end, patientId, actorId, action, reason,
				PageRequest.of(page, size, Sort.by("createdAt", "id").descending()));
		Map<UUID, String> staffNames = this.staff.namesOf(found.stream()
			.filter(entry -> entry.getActorType() == Actor.Type.STAFF)
			.map(AccessEntry::getActorId)
			.distinct()
			.toList());
		Map<UUID, String> patientNames = this.patients
			.namesOf(found.stream().map(AccessEntry::getPatientId).filter(Objects::nonNull).distinct().toList());
		return PageResponse.of(found, entry -> new AccessEntryResponse(entry.getId(), entry.getCreatedAt(),
				entry.getActorType(), entry.getActorId(), name(staffNames, entry.getActorId()), entry.getAction(),
				entry.getRecordType(), entry.getRecordId(), entry.getPatientId(), name(patientNames, entry.getPatientId()),
				entry.getReason(), entry.getCorrelationId()));
	}

	private static String name(Map<UUID, String> names, UUID id) {
		return (id != null) ? names.get(id) : null;
	}

	record AccessEntryResponse(UUID id, Instant at, Actor.Type actorType,
			@Schema(description = "Account of staff; conversation of a patient or the AI receptionist") UUID actorId,
			@Schema(description = "Only for staff") String actorName, AccessAction action, AccessedRecord.Type recordType,
			UUID recordId, UUID patientId, @PersonalData String patientName,
			@Schema(description = "Why a masked phone number or date of birth was shown; only for REVEALED") RevealReason reason,
			@Schema(description = "Finds the request in the application's logs") String correlationId) {

		@Override
		public String toString() {
			return "AccessEntryResponse[" + this.id + "]";
		}

	}

}
