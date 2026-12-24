package com.niva.backend.notification.application;

import java.time.Instant;
import java.util.List;

import com.niva.backend.notification.domain.WhatsAppOptIn;
import com.niva.backend.notification.domain.WhatsAppOptInRepository;
import com.niva.backend.patient.PatientDataSource;
import com.niva.backend.patient.PatientInfo;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Whether the patient's own number gets messages on WhatsApp. Family members have no number of their own, so the
 * choice belongs to the holder of the number and is erased with them only.
 */
@Component
@Order(3)
class WhatsAppOptInData implements PatientDataSource {

	private final WhatsAppOptInRepository optIns;

	WhatsAppOptInData(WhatsAppOptInRepository optIns) {
		this.optIns = optIns;
	}

	@Override
	public String name() {
		return "whatsapp";
	}

	@Override
	public List<ExportedChoice> export(PatientInfo patient) {
		if (patient.phone() == null) {
			return List.of();
		}
		return this.optIns.findByPhoneHash(WhatsAppMessaging.hash(patient.phone()))
			.map(WhatsAppOptInData::exported)
			.stream()
			.toList();
	}

	@Override
	public void erase(PatientInfo patient) {
		if (patient.phone() != null) {
			this.optIns.deleteByPhoneHash(WhatsAppMessaging.hash(patient.phone()));
		}
	}

	private static ExportedChoice exported(WhatsAppOptIn optIn) {
		return new ExportedChoice(optIn.getOptedInAt(), optIn.getOptedOutAt());
	}

	record ExportedChoice(Instant optedInAt, Instant optedOutAt) {
	}

}
