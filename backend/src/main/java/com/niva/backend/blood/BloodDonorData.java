package com.niva.backend.blood;

import java.time.Instant;
import java.util.List;

import com.niva.backend.blood.domain.BloodDonor;
import com.niva.backend.blood.domain.BloodDonorRepository;
import com.niva.backend.blood.domain.ContactReveal;
import com.niva.backend.blood.domain.ContactRevealRepository;
import com.niva.backend.patient.PatientDataSource;
import com.niva.backend.patient.PatientInfo;
import com.niva.backend.shared.privacy.PersonalData;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Blood Finder data of a patient, found by their own number: their registration as a donor, when their number was
 * given to callers, and when they were given a donor's number. Family members have no number of their own, so
 * nothing is found for them.
 */
@Component
@Order(3)
class BloodDonorData implements PatientDataSource {

	private final BloodDonorRepository donors;

	private final ContactRevealRepository reveals;

	BloodDonorData(BloodDonorRepository donors, ContactRevealRepository reveals) {
		this.donors = donors;
		this.reveals = reveals;
	}

	@Override
	public String name() {
		return "bloodFinder";
	}

	@Override
	public List<ExportedBloodFinder> export(PatientInfo patient) {
		if (patient.phone() == null) {
			return List.of();
		}
		ExportedDonor donor = this.donors.findByPhone(patient.phone()).map(this::exported).orElse(null);
		List<Instant> received = times(this.reveals.findByRequesterHashOrderByRevealedAt(BloodFinder.sha256(patient.phone())));
		if (donor == null && received.isEmpty()) {
			return List.of();
		}
		return List.of(new ExportedBloodFinder(donor, received));
	}

	/**
	 * Deletes the donor, and with them the record of who got their number. Where the patient got a donor's number,
	 * the record stays for the donor's daily limit but no longer leads to the patient.
	 */
	@Override
	public void erase(PatientInfo patient) {
		if (patient.phone() == null) {
			return;
		}
		this.donors.findByPhone(patient.phone()).ifPresent(donor -> {
			this.reveals.deleteAll(this.reveals.findByDonorIdOrderByRevealedAt(donor.getId()));
			this.donors.delete(donor);
		});
		this.reveals.findByRequesterHashOrderByRevealedAt(BloodFinder.sha256(patient.phone()))
			.forEach(ContactReveal::forgetRequester);
	}

	private ExportedDonor exported(BloodDonor donor) {
		return new ExportedDonor(donor.getFullName(), donor.getPhone(), donor.getBloodGroup(), donor.getDistrict(),
				donor.isSharePhone(), donor.getConsentAt(), donor.getConsentBy() != null, donor.getRegisteredAt(),
				donor.getWithdrawnAt(), times(this.reveals.findByDonorIdOrderByRevealedAt(donor.getId())));
	}

	private static List<Instant> times(List<ContactReveal> reveals) {
		return reveals.stream().map(ContactReveal::getRevealedAt).toList();
	}

	/**
	 * @param asDonor null if the patient never registered as a donor
	 * @param donorNumbersReceivedAt when the patient was given a donor's number; the donors are not named
	 */
	record ExportedBloodFinder(ExportedDonor asDonor, List<Instant> donorNumbersReceivedAt) {
	}

	/**
	 * @param consentRecordedByStaff false if the donor registered themselves
	 * @param numberGivenAt when callers were given the donor's number; the callers are not named
	 */
	record ExportedDonor(@PersonalData String fullName, @PersonalData String phone, BloodGroup bloodGroup,
			String district, boolean sharePhone, Instant consentAt, boolean consentRecordedByStaff,
			Instant registeredAt, Instant withdrawnAt, List<Instant> numberGivenAt) {

		@Override
		public String toString() {
			return "ExportedDonor[***]";
		}

	}

}
