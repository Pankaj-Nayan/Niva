package com.niva.backend.appointment.application;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.niva.backend.appointment.AppointmentEvent;
import com.niva.backend.appointment.domain.Appointment;
import com.niva.backend.appointment.domain.AppointmentRepository;
import com.niva.backend.hospital.HospitalDirectory;
import com.niva.backend.hospital.HospitalInfo;
import com.niva.backend.shared.tenancy.TenantContext;
import com.niva.backend.shared.tenancy.TenantContext.TenantScope;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Limit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Announces due reminders, one hospital at a time in that hospital's scope. */
@Component
public class ReminderJob {

	private static final int BATCH_SIZE = 100;

	private final AppointmentRepository appointments;

	private final HospitalDirectory hospitals;

	private final ApplicationEventPublisher events;

	private final TransactionTemplate transactions;

	private final Clock clock;

	ReminderJob(AppointmentRepository appointments, HospitalDirectory hospitals, ApplicationEventPublisher events,
			TransactionTemplate transactions, Clock clock) {
		this.appointments = appointments;
		this.hospitals = hospitals;
		this.events = events;
		this.transactions = transactions;
		this.clock = clock;
	}

	@Scheduled(fixedDelayString = "${niva.appointment.reminder-poll-interval:1m}")
	public void sendDueReminders() {
		for (HospitalInfo hospital : this.hospitals.activeHospitals()) {
			TenantContext.runAs(TenantScope.hospital(hospital.id()), () -> {
				while (announceBatch(hospital.id()) == BATCH_SIZE) {
					// continue with the next batch
				}
			});
		}
	}

	private int announceBatch(UUID hospitalId) {
		return this.transactions.execute(status -> {
			Instant now = this.clock.instant();
			List<Appointment> due = this.appointments.findReminderDueForUpdate(now, Limit.of(BATCH_SIZE));
			for (Appointment appointment : due) {
				appointment.reminderSent();
				this.events.publishEvent(new AppointmentEvent(AppointmentEvent.Type.REMINDER_DUE, appointment.getId(),
						hospitalId, appointment.getPatientId(), appointment.getDoctorId(), appointment.getStartAt()));
			}
			return due.size();
		});
	}

}
