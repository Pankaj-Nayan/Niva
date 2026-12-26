package com.niva.backend.blood;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.niva.backend.blood.domain.BloodBank;
import com.niva.backend.blood.domain.BloodBankRepository;
import com.niva.backend.blood.domain.BloodDonor;
import com.niva.backend.blood.domain.BloodDonorRepository;
import com.niva.backend.blood.domain.ContactReveal;
import com.niva.backend.blood.domain.ContactRevealRepository;
import com.niva.backend.hospital.HospitalDirectory;
import com.niva.backend.patient.PatientDirectory;
import com.niva.backend.shared.privacy.PersonalData;
import com.niva.backend.shared.web.InvalidRequestException;
import com.niva.backend.shared.web.ResourceNotFoundException;
import com.niva.backend.shared.web.TooManyRequestsException;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Blood banks and volunteer donors of the current hospital. */
@Service
@Transactional(readOnly = true)
public class BloodFinder {

	public static final int MAX_BANKS = 500;

	private static final Duration DAY = Duration.ofDays(1);

	private final BloodBankRepository banks;

	private final BloodDonorRepository donors;

	private final ContactRevealRepository reveals;

	private final HospitalDirectory hospitals;

	private final PatientDirectory patients;

	private final BloodProperties properties;

	private final Clock clock;

	BloodFinder(BloodBankRepository banks, BloodDonorRepository donors, ContactRevealRepository reveals,
			HospitalDirectory hospitals, PatientDirectory patients, BloodProperties properties, Clock clock) {
		this.banks = banks;
		this.donors = donors;
		this.reveals = reveals;
		this.hospitals = hospitals;
		this.patients = patients;
		this.properties = properties;
		this.clock = clock;
	}

	public List<Bank> banks() {
		return this.banks.findAllByOrderByDistrictAscNameAsc().stream().map(Bank::of).toList();
	}

	/** Replaces the hospital's list with the one of a verified source file. */
	@Transactional
	public List<Bank> importBanks(String source, List<NewBank> entries, UUID adminId) {
		if (entries.size() > MAX_BANKS) {
			throw new InvalidRequestException("At most " + MAX_BANKS + " blood banks");
		}
		if (entries.stream().anyMatch(entry -> (entry.latitude() == null) != (entry.longitude() == null))) {
			throw new InvalidRequestException("A blood bank has a latitude without a longitude, or the other way round");
		}
		LocalDate today = LocalDate.now(this.clock.withZone(this.hospitals.current().timeZone()));
		if (entries.stream().anyMatch(entry -> entry.verifiedOn().isAfter(today))) {
			throw new InvalidRequestException("A blood bank was verified on a day in the future");
		}
		this.banks.deleteAllOf(this.hospitals.current().id());
		this.banks.flush();
		Instant now = this.clock.instant();
		this.banks.saveAll(entries.stream()
			.map(entry -> BloodBank.imported(entry.name(), entry.address(), entry.district(), entry.phone(),
					entry.openAllDay(), entry.latitude(), entry.longitude(), source, entry.verifiedOn(), adminId, now))
			.toList());
		return banks();
	}

	/** All donors, with their numbers. For the hospital's staff, who call them. */
	public List<Donor> donorsForStaff(BloodGroup group) {
		return this.donors.findAllForStaff(group).stream().map(this::forStaff).toList();
	}

	/** Registers a donor whose consent a member of staff recorded. */
	@Transactional
	public Donor registerByStaff(NewDonor donor, UUID staffId) {
		String phone = this.patients.normalizePhone(donor.phone());
		return forStaff(agree(phone, donor, staffId));
	}

	@Transactional
	public Donor withdrawByStaff(UUID id) {
		BloodDonor donor = this.donors.findOneById(id).orElseThrow(() -> new ResourceNotFoundException("Donor"));
		donor.withdraw(this.clock.instant());
		return forStaff(donor);
	}

	/** A donor's number, for staff who call them. The caller writes the reveal to the access log. */
	public String donorPhone(UUID id) {
		return this.donors.findOneById(id).map(BloodDonor::getPhone).orElseThrow(() -> new ResourceNotFoundException("Donor"));
	}

	/** The donor registered with a verified number, if any and not withdrawn. */
	public Optional<Donor> donorOf(String verifiedPhone) {
		return this.donors.findByPhone(verifiedPhone).filter(BloodDonor::isActive).map(this::forStaff);
	}

	/** The holder of a verified number registers as a donor, or changes the details. */
	@Transactional
	public Donor registerSelf(String verifiedPhone, NewDonor donor) {
		return forStaff(agree(verifiedPhone, donor, null));
	}

	@Transactional
	public void withdrawSelf(String verifiedPhone) {
		this.donors.findByPhone(verifiedPhone).ifPresent(donor -> donor.withdraw(this.clock.instant()));
	}

	/**
	 * Donors of a group, for a caller with a verified number: first names only. Those who agreed to share their
	 * number can be asked for it; the others only by the hospital.
	 */
	public Search search(BloodGroup group, String district, String verifiedPhone) {
		List<BloodDonor> found = this.donors.findActive(group, (district == null || district.isBlank()) ? null
				: district.strip())
			.stream()
			.filter(donor -> !donor.getPhone().equals(verifiedPhone))
			.toList();
		List<DonorChoice> sharing = found.stream()
			.filter(BloodDonor::isSharePhone)
			.map(donor -> new DonorChoice(donor.getId(), donor.firstName(), donor.getDistrict()))
			.toList();
		return new Search(banks(), sharing, found.size() - sharing.size());
	}

	/**
	 * A donor's number, for a caller with a verified number, if the donor agreed. Limited per caller and per donor
	 * a day; asking again for the same donor within a day doesn't count.
	 */
	@Transactional
	public String contact(UUID donorId, String verifiedPhone) {
		BloodDonor donor = this.donors.findOneById(donorId)
			.filter(BloodDonor::isActive)
			.filter(BloodDonor::isSharePhone)
			.orElseThrow(() -> new ResourceNotFoundException("Donor"));
		String requester = sha256(verifiedPhone);
		Instant now = this.clock.instant();
		Instant since = now.minus(DAY);
		if (this.reveals.existsByDonorIdAndRequesterHashAndRevealedAtAfter(donorId, requester, since)) {
			return donor.getPhone();
		}
		if (this.reveals.countByRequesterHashAndRevealedAtAfter(requester, since) >= this.properties.revealsPerRequester()
				|| this.reveals.countByDonorIdAndRevealedAtAfter(donorId, since) >= this.properties.revealsPerDonor()) {
			throw new TooManyRequestsException();
		}
		this.reveals.save(ContactReveal.of(donorId, requester, now));
		return donor.getPhone();
	}

	private BloodDonor agree(String phone, NewDonor details, UUID consentBy) {
		Instant now = this.clock.instant();
		BloodDonor donor = this.donors.findByPhone(phone).orElseGet(() -> BloodDonor.register(phone, now));
		donor.agree(details.fullName(), details.bloodGroup(), details.district(), details.sharePhone(), consentBy, now);
		return this.donors.save(donor);
	}

	private Donor forStaff(BloodDonor donor) {
		return new Donor(donor.getId(), donor.getFullName(), donor.getPhone(), donor.getBloodGroup(), donor.getDistrict(),
				donor.isSharePhone(), donor.getConsentBy() == null, donor.getConsentAt(), donor.isActive(),
				this.reveals.countByDonorId(donor.getId()));
	}

	/** Of a verified number, as {@code blood_contact_reveals} keeps it. */
	static String sha256(String value) {
		try {
			return HexFormat.of()
				.formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException(ex);
		}
	}

	/** Latitude and longitude: both, or neither when the source doesn't say. */
	public record NewBank(String name, String address, String district, String phone, boolean openAllDay,
			BigDecimal latitude, BigDecimal longitude, LocalDate verifiedOn) {
	}

	/** Latitude and longitude are null when the source doesn't say where the bank is. */
	public record Bank(UUID id, String name, String address, String district, String phone, boolean openAllDay,
			BigDecimal latitude, BigDecimal longitude, String source, LocalDate verifiedOn) {

		static Bank of(BloodBank bank) {
			return new Bank(bank.getId(), bank.getName(), bank.getAddress(), bank.getDistrict(), bank.getPhone(),
					bank.isOpenAllDay(), bank.getLatitude(), bank.getLongitude(), bank.getSource(), bank.getVerifiedOn());
		}

	}

	/** @param phone null when the donor registered themselves */
	public record NewDonor(@PersonalData String fullName, @PersonalData String phone, BloodGroup bloodGroup,
			String district, boolean sharePhone) {

		@Override
		public String toString() {
			return "NewDonor[***]";
		}

	}

	/**
	 * @param self whether the donor registered themselves
	 * @param timesShared how often the number was given to callers
	 */
	public record Donor(UUID id, @PersonalData String fullName, @PersonalData String phone, BloodGroup bloodGroup,
			String district, boolean sharePhone, boolean self, Instant consentAt, boolean active, long timesShared) {

		@Override
		public String toString() {
			return "Donor[" + this.id + "]";
		}

	}

	public record DonorChoice(UUID id, @PersonalData String firstName, String district) {

		@Override
		public String toString() {
			return "DonorChoice[" + this.id + "]";
		}

	}

	/** @param otherDonors donors whom only the hospital calls */
	public record Search(List<Bank> banks, List<DonorChoice> donors, long otherDonors) {
	}

}
