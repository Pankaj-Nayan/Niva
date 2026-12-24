package com.niva.backend.notification.application;

import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.niva.backend.appointment.AppointmentEvent;
import com.niva.backend.doctor.DoctorDirectory;
import com.niva.backend.hospital.HospitalDirectory;
import com.niva.backend.hospital.HospitalInfo;
import com.niva.backend.notification.NotificationChannel;
import com.niva.backend.notification.domain.NotificationTemplate;
import com.niva.backend.patient.PatientDirectory;
import com.niva.backend.patient.PatientInfo;
import com.niva.backend.shared.i18n.Language;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Messages to patients: on WhatsApp if their number opted in, otherwise by e-mail if the address is known, otherwise by
 * SMS.
 */
@Component
class AppointmentNotifications {

	private static final Logger log = LoggerFactory.getLogger(AppointmentNotifications.class);

	private static final Map<Language, DateTimeFormatter> WHEN = Arrays.stream(Language.values())
		.collect(Collectors.toMap(Function.identity(),
				language -> DateTimeFormatter.ofPattern("EEE d MMM yyyy, h:mm a", language.locale())));

	private final NotificationOutbox outbox;

	private final HospitalDirectory hospitals;

	private final DoctorDirectory doctors;

	private final PatientDirectory patients;

	private final WhatsAppMessaging whatsApp;

	AppointmentNotifications(NotificationOutbox outbox, HospitalDirectory hospitals, DoctorDirectory doctors,
			PatientDirectory patients, WhatsAppMessaging whatsApp) {
		this.whatsApp = whatsApp;
		this.outbox = outbox;
		this.hospitals = hospitals;
		this.doctors = doctors;
		this.patients = patients;
	}

	@EventListener
	void on(AppointmentEvent event) {
		HospitalInfo hospital = this.hospitals.find(event.hospitalId()).orElseThrow();
		PatientInfo patient = this.patients.find(event.patientId()).orElseThrow();
		String doctor = this.doctors.find(event.doctorId()).orElseThrow().fullName();
		Language language = (patient.language() != null) ? patient.language() : hospital.language();
		String phone = patient.contactPhone();
		boolean byWhatsApp = phone != null && this.whatsApp.senderFor(phone).isPresent();
		boolean byEmail = !byWhatsApp && patient.email() != null;
		if (!byEmail && phone == null) {
			log.info("Appointment {}: the patient can't be reached, no message", event.appointmentId());
			return; // a family member whose guardian's data was deleted
		}
		NotificationChannel channel = byWhatsApp ? NotificationChannel.WHATSAPP
				: byEmail ? NotificationChannel.EMAIL : NotificationChannel.SMS;
		this.outbox.enqueue(event.hospitalId(), channel, templateFor(event.type()), language,
				byEmail ? patient.email() : phone, event.appointmentId(),
				Map.of("hospital", hospital.name(), "patient", patient.fullName(), "doctor", doctor, "when",
						WHEN.get(language).format(event.startAt().atZone(hospital.timeZone()))));
	}

	private static NotificationTemplate templateFor(AppointmentEvent.Type type) {
		return switch (type) {
			case BOOKED -> NotificationTemplate.APPOINTMENT_BOOKED;
			case RESCHEDULED -> NotificationTemplate.APPOINTMENT_RESCHEDULED;
			case CANCELLED -> NotificationTemplate.APPOINTMENT_CANCELLED;
			case REMINDER_DUE -> NotificationTemplate.APPOINTMENT_REMINDER;
		};
	}

}
