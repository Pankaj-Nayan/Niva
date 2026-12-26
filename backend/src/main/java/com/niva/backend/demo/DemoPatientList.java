package com.niva.backend.demo;

import java.util.List;

import com.niva.backend.receptionist.DemoPatients;
import com.niva.backend.shared.i18n.Language;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** The people of the demo hospital a visitor can sign in as. {@link DemoDataInitializer} creates their records. */
@Component
@Profile("demo & !prod")
class DemoPatientList implements DemoPatients {

	/** Made up, like their numbers. */
	static final List<DemoPatient> ALL = List.of(
			new DemoPatient("meenakshi", "Meenakshi Kulkarni", "+919000000011", Language.KANNADA, Story.VISIT),
			new DemoPatient("devraj", "Devraj Thakur", "+919000000012", Language.HINDI, Story.MEDICINES),
			new DemoPatient("savitri", "Savitri Bhat", "+919000000013", Language.KANNADA, Story.FAMILY),
			new DemoPatient("nikhil", "Nikhil Fernandes", "+919000000014", Language.ENGLISH, Story.NEW));

	@Override
	public List<DemoPatient> of(String hospitalCode) {
		return DemoDataInitializer.HOSPITAL_CODE.equals(hospitalCode) ? ALL : List.of();
	}

}
