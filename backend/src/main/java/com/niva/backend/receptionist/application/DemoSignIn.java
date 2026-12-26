package com.niva.backend.receptionist.application;

import java.util.List;
import java.util.Optional;

import com.niva.backend.audit.AccessTrail;
import com.niva.backend.audit.AccessedRecord;
import com.niva.backend.hospital.HospitalInfo;
import com.niva.backend.patient.PatientDirectory;
import com.niva.backend.patient.PatientInfo;
import com.niva.backend.receptionist.DemoPatients;
import com.niva.backend.receptionist.DemoPatients.DemoPatient;
import com.niva.backend.receptionist.application.PatientDevices.SignedIn;
import com.niva.backend.shared.i18n.Language;
import com.niva.backend.shared.tenancy.TenantContext;
import com.niva.backend.shared.tenancy.TenantContext.TenantScope;
import com.niva.backend.shared.web.ResourceNotFoundException;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Signs a visitor in as one of the made-up patients of the demo hospital, without a code. Only where
 * {@link DemoPatients} exists, which is the {@code demo} profile; everywhere else there is nobody to choose. The
 * phone number never comes from the request, so no other patient can be reached this way.
 */
@Service
public class DemoSignIn {

	private final Optional<DemoPatients> demo;

	private final PatientVerification verification;

	private final PatientDirectory patients;

	private final PatientDevices devices;

	private final AccessTrail trail;

	private final TransactionTemplate transactions;

	DemoSignIn(Optional<DemoPatients> demo, PatientVerification verification, PatientDirectory patients,
			PatientDevices devices, AccessTrail trail, TransactionTemplate transactions) {
		this.demo = demo;
		this.verification = verification;
		this.patients = patients;
		this.devices = devices;
		this.trail = trail;
		this.transactions = transactions;
	}

	/** Empty outside the demo. Leaves out patients whose record is gone. */
	public List<DemoPatient> offeredAt(HospitalInfo hospital) {
		List<DemoPatient> all = this.demo.map(patients -> patients.of(hospital.slug())).orElse(List.of());
		if (all.isEmpty()) {
			return all;
		}
		return TenantContext.callAs(TenantScope.hospital(hospital.id()),
				() -> all.stream().filter(patient -> this.patients.findByPhone(patient.phone()).isPresent()).toList());
	}

	/**
	 * @param previousDevice the token of whoever is signed in on this device until now, or null: they are signed out
	 */
	public SignedIn signIn(String slug, String demoPatient, Language language, String deviceName, String previousDevice,
			String clientIp) {
		HospitalInfo hospital = this.verification.hospital(slug, clientIp);
		DemoPatient chosen = this.demo.map(patients -> patients.of(hospital.slug()))
			.orElse(List.of())
			.stream()
			.filter(patient -> patient.id().equals(demoPatient))
			.findFirst()
			.orElseThrow(DemoSignIn::unknown);
		SignedIn signedIn = TenantContext.callAs(TenantScope.hospital(hospital.id()),
				() -> this.transactions.execute(status -> signIn(chosen, language, deviceName)));
		if (previousDevice != null) {
			this.devices.forget(hospital.id(), previousDevice);
		}
		return signedIn;
	}

	/** In one transaction, so that nobody is signed in without an entry in the access log. */
	private SignedIn signIn(DemoPatient chosen, Language language, String deviceName) {
		PatientInfo patient = this.patients.findByPhone(chosen.phone()).orElseThrow(DemoSignIn::unknown);
		SignedIn signedIn = this.devices.remember(patient.phone(), deviceName, language);
		this.trail.demoSignIn(AccessedRecord.patient(patient.id()), signedIn.access().conversationId());
		return signedIn;
	}

	private static ResourceNotFoundException unknown() {
		return new ResourceNotFoundException("Demo patient");
	}

}
