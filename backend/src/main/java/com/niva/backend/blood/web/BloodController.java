package com.niva.backend.blood.web;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.niva.backend.audit.AccessTrail;
import com.niva.backend.audit.AccessedRecord;
import com.niva.backend.audit.RevealReason;
import com.niva.backend.blood.BloodFinder;
import com.niva.backend.blood.BloodFinder.Bank;
import com.niva.backend.blood.BloodFinder.Donor;
import com.niva.backend.blood.BloodFinder.NewBank;
import com.niva.backend.blood.BloodFinder.NewDonor;
import com.niva.backend.blood.BloodGroup;
import com.niva.backend.shared.privacy.Masks;
import com.niva.backend.shared.privacy.PersonalData;
import com.niva.backend.shared.security.Access;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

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

/**
 * The hospital's list of blood banks, imported from a verified source file, and its volunteer donors. Staff see
 * donors' numbers to call them; callers get a number only if the donor agreed (My Care).
 */
@RestController
@RequestMapping("/api/v1/blood")
@Tag(name = "Blood Finder")
class BloodController {

	private final BloodFinder finder;

	private final AccessTrail trail;

	BloodController(BloodFinder finder, AccessTrail trail) {
		this.finder = finder;
		this.trail = trail;
	}

	@Operation(summary = "List blood banks", description = "By district, as the imported source lists them.")
	@GetMapping("/banks")
	@PreAuthorize(Access.STAFF)
	List<BankResponse> bloodBanks() {
		return this.finder.banks().stream().map(BankResponse::from).toList();
	}

	@Operation(summary = "Import blood banks", description = "Replaces the list with that of a verified source file, "
			+ "such as the state's directory. Each entry has the day the source last verified it. At most 500.")
	@PutMapping("/banks")
	@PreAuthorize(Access.HOSPITAL_ADMIN)
	List<BankResponse> importBloodBanks(@Valid @RequestBody ImportRequest request, @AuthenticationPrincipal Jwt jwt) {
		return this.finder
			.importBanks(request.source(), request.banks().stream().map(BankRequest::bank).toList(),
					UUID.fromString(jwt.getSubject()))
			.stream()
			.map(BankResponse::from)
			.toList();
	}

	@Operation(summary = "List donors", description = "Withdrawn donors last. Numbers are masked; viewing the list is "
			+ "written to the access log.")
	@GetMapping("/donors")
	@PreAuthorize(Access.FRONT_DESK)
	List<DonorResponse> donors(@RequestParam(required = false) BloodGroup bloodGroup) {
		List<Donor> donors = this.finder.donorsForStaff(bloodGroup);
		this.trail.viewed(donors.stream().map(donor -> AccessedRecord.donor(donor.id())).toList());
		return donors.stream().map(DonorResponse::masked).toList();
	}

	@Operation(summary = "Show a donor's number", description = "To call them. Masked elsewhere. Every reveal is "
			+ "written to the access log with its reason.")
	@PostMapping("/donors/{id}/reveal")
	@PreAuthorize(Access.FRONT_DESK)
	RevealedPhone revealDonorPhone(@PathVariable UUID id, @Valid @RequestBody RevealRequest request) {
		String phone = this.finder.donorPhone(id);
		this.trail.revealed(AccessedRecord.donor(id), request.reason());
		return new RevealedPhone(phone);
	}

	@Operation(summary = "Register a donor", description = "With the donor's consent, given to the member of staff. "
			+ "A number registered already is updated.")
	@PostMapping("/donors")
	@ResponseStatus(HttpStatus.CREATED)
	@PreAuthorize(Access.FRONT_DESK)
	DonorResponse registerDonor(@Valid @RequestBody DonorRequest request, @AuthenticationPrincipal Jwt jwt) {
		return DonorResponse.from(this.finder.registerByStaff(request.donor(), UUID.fromString(jwt.getSubject())));
	}

	@Operation(summary = "Withdraw a donor", description = "Nobody is told about the donor any more.")
	@PostMapping("/donors/{id}/withdraw")
	@PreAuthorize(Access.FRONT_DESK)
	DonorResponse withdrawDonor(@PathVariable UUID id) {
		return DonorResponse.masked(this.finder.withdrawByStaff(id));
	}

	record ImportRequest(
			@Schema(description = "The file the list comes from, such as \"State blood bank directory, Dec 2026\"") @NotBlank @Size(
					max = 200) String source,
			@NotNull @Size(max = 500) List<@Valid BankRequest> banks) {
	}

	record BankRequest(@NotBlank @Size(max = 200) String name, @NotBlank @Size(max = 300) String address,
			@NotBlank @Size(max = 100) String district, @Size(max = 30) String phone, boolean openAllDay,
			@Schema(description = "Degrees, for the distance and the way there. With the longitude, or neither") @DecimalMin("-90") @DecimalMax("90") BigDecimal latitude,
			@DecimalMin("-180") @DecimalMax("180") BigDecimal longitude,
			@Schema(description = "When the source last verified the entry") @NotNull LocalDate verifiedOn) {

		NewBank bank() {
			return new NewBank(this.name, this.address, this.district, this.phone, this.openAllDay, this.latitude,
					this.longitude, this.verifiedOn);
		}

	}

	record BankResponse(UUID id, String name, String address, String district,
			@Schema(description = "The bank's public number") String phone, boolean openAllDay,
			@Schema(description = "Degrees; null when the source doesn't say where the bank is") BigDecimal latitude,
			BigDecimal longitude, String source, LocalDate verifiedOn) {

		static BankResponse from(Bank bank) {
			return new BankResponse(bank.id(), bank.name(), bank.address(), bank.district(), bank.phone(),
					bank.openAllDay(), bank.latitude(), bank.longitude(), bank.source(), bank.verifiedOn());
		}

	}

	record DonorRequest(@PersonalData @NotBlank @Size(max = 100) String fullName,
			@PersonalData @NotBlank @Size(max = 30) String phone, @NotNull BloodGroup bloodGroup,
			@NotBlank @Size(max = 100) String district,
			@Schema(description = "The donor agrees that callers with a verified number get it") boolean sharePhone,
			@Schema(description = "The donor agreed to be asked for blood") @NotNull @AssertTrue Boolean consent) {

		NewDonor donor() {
			return new NewDonor(this.fullName, this.phone, this.bloodGroup, this.district, this.sharePhone);
		}

		@Override
		public String toString() {
			return "DonorRequest[***]";
		}

	}

	record RevealRequest(@NotNull RevealReason reason) {
	}

	record RevealedPhone(@PersonalData String phone) {

		@Override
		public String toString() {
			return "RevealedPhone[***]";
		}

	}

	record DonorResponse(UUID id, @PersonalData String fullName,
			@Schema(description = "Masked, only the last four digits, except right after registering the donor")
			@PersonalData String phone,
			BloodGroup bloodGroup,
			String district, boolean sharePhone,
			@Schema(description = "Registered by the donor, not by staff") boolean self, Instant consentAt,
			boolean active, @Schema(description = "How often callers got the number") long timesShared) {

		/** Right after staff typed the number. */
		static DonorResponse from(Donor donor) {
			return of(donor, donor.phone());
		}

		static DonorResponse masked(Donor donor) {
			return of(donor, Masks.phone(donor.phone()));
		}

		private static DonorResponse of(Donor donor, String phone) {
			return new DonorResponse(donor.id(), donor.fullName(), phone, donor.bloodGroup(), donor.district(),
					donor.sharePhone(), donor.self(), donor.consentAt(), donor.active(), donor.timesShared());
		}

		@Override
		public String toString() {
			return "DonorResponse[" + this.id + "]";
		}

	}

}
