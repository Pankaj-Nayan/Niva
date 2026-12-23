package com.niva.backend.receptionist.application;

import java.time.Instant;
import java.util.List;

import com.niva.backend.patient.PatientDataSource;
import com.niva.backend.patient.PatientInfo;
import com.niva.backend.receptionist.domain.PatientDeviceRepository;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Devices on which the patient's verified number is signed in. */
@Component
@Order(4)
class PatientDeviceData implements PatientDataSource {

	private final PatientDeviceRepository devices;

	PatientDeviceData(PatientDeviceRepository devices) {
		this.devices = devices;
	}

	@Override
	public String name() {
		return "devices";
	}

	@Override
	public List<ExportedDevice> export(PatientInfo patient) {
		if (patient.phone() == null) {
			return List.of(); // a family member: the devices are their guardian's
		}
		return this.devices.findByPhoneOrderByLastUsedAtDesc(patient.phone())
			.stream()
			.map(device -> new ExportedDevice(device.getName(), device.getCreatedAt(), device.getLastUsedAt()))
			.toList();
	}

	@Override
	public void erase(PatientInfo patient) {
		if (patient.phone() == null) {
			return;
		}
		this.devices.deleteOf(patient.phone());
	}

	record ExportedDevice(String name, Instant signedInAt, Instant lastUsedAt) {
	}

}
