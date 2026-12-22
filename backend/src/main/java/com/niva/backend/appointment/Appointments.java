package com.niva.backend.appointment;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.niva.backend.appointment.application.AppointmentProperties;
import com.niva.backend.appointment.domain.Appointment;
import com.niva.backend.appointment.domain.AppointmentRepository;
import com.niva.backend.appointment.domain.QueueTokenRepository;
import com.niva.backend.audit.AccessAction;
import com.niva.backend.audit.AccessTrail;
import com.niva.backend.audit.AccessedRecord;
import com.niva.backend.doctor.DoctorAvailability;
import com.niva.backend.doctor.DoctorDirectory;
import com.niva.backend.doctor.DoctorInfo;
import com.niva.backend.doctor.Slot;
import com.niva.backend.hospital.HospitalDirectory;
import com.niva.backend.patient.PatientDirectory;
import com.niva.backend.shared.web.ConflictException;
import com.niva.backend.shared.web.InvalidRequestException;
import com.niva.backend.shared.web.ResourceNotFoundException;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The booking lifecycle in the current hospital, used by staff endpoints and the AI receptionist
 * alike. Bookings first lock the doctor and then check availability. {@code READ_COMMITTED} makes
 * that check see what the previous lock holder committed.
 */
@Service
public class Appointments {

	private static final int MAX_LIST_DAYS = 62;

	private final AppointmentRepository appointments;

	private final QueueTokenRepository queueTokens;

	private final DoctorDirectory doctors;

	private final DoctorAvailability availability;

	private final PatientDirectory patients;

	private final HospitalDirectory hospitals;

	private final ApplicationEventPublisher events;

	private final AccessTrail trail;

	private final Duration reminderLead;

	private final Clock clock;

	Appointments(AppointmentRepository appointments, QueueTokenRepository queueTokens, DoctorDirectory doctors,
			DoctorAvailability availability, PatientDirectory patients, HospitalDirectory hospitals, ApplicationEventPublisher events,
			AccessTrail trail, AppointmentProperties properties, Clock clock) {
		this.appointments = appointments;
		this.queueTokens = queueTokens;
		this.doctors = doctors;
		this.availability = availability;
		this.patients = patients;
		this.hospitals = hospitals;
		this.events = events;
		this.trail = trail;
		this.reminderLead = properties.reminderLead();
		this.clock = clock;
	}

	@Transactional(isolation = Isolation.READ_COMMITTED)
	public BookingResult book(BookingCommand command) {
		DoctorInfo doctor = this.doctors.lockForBooking(command.doctorId())
			.orElseThrow(() -> new ResourceNotFoundException("Doctor"));
		String requestHash = hash(command);
		if (command.idempotencyKey() != null) {
			Optional<Appointment> earlier = this.appointments.findByIdempotencyKey(command.idempotencyKey());
			if (earlier.isPresent()) {
				if (!requestHash.equals(earlier.get().getRequestHash())) {
					throw new ConflictException("The idempotency key was already used for a different booking");
				}
				return new BookingResult(toInfo(earlier.get()), true);
			}
		}
		this.patients.lock(command.patientId()); // their data could be about to be deleted
		if (this.patients.find(command.patientId()).filter(patient -> !patient.anonymized()).isEmpty()) {
			throw new ResourceNotFoundException("Patient");
		}
		Slot slot = requireFreeSlot(doctor.id(), command.startAt(), null);
		Appointment appointment = Appointment.book(command, doctor.departmentId(), slot.endAt(), requestHash,
				reminderDue(slot.startAt()), this.clock.instant());
		save(appointment);
		record(AccessAction.BOOKED, appointment);
		publish(AppointmentEvent.Type.BOOKED, appointment);
		return new BookingResult(toInfo(appointment), false);
	}

	/** Moves the appointment to another free slot of the same doctor. */
	@Transactional(isolation = Isolation.READ_COMMITTED)
	public AppointmentInfo reschedule(UUID id, Instant startAt) {
		Appointment appointment = require(id);
		this.doctors.lockForBooking(appointment.getDoctorId());
		if (appointment.getStatus() != AppointmentStatus.BOOKED) {
			throw new ConflictException("Only a booked appointment can be rescheduled");
		}
		if (appointment.getStartAt().equals(startAt)) {
			return toInfo(appointment);
		}
		Slot slot = requireFreeSlot(appointment.getDoctorId(), startAt, id);
		appointment.reschedule(slot.startAt(), slot.endAt(), reminderDue(slot.startAt()));
		save(appointment);
		leaveQueue(appointment);
		record(AccessAction.MOVED, appointment);
		publish(AppointmentEvent.Type.RESCHEDULED, appointment);
		return toInfo(appointment);
	}

	@Transactional
	public AppointmentInfo cancel(UUID id, String reason) {
		Appointment appointment = transition(id, AppointmentStatus.CANCELLED);
		appointment.setCancelReason(reason);
		record(AccessAction.CANCELLED, appointment);
		if (appointment.getStartAt().isAfter(this.clock.instant())) {
			publish(AppointmentEvent.Type.CANCELLED, appointment); // nobody needs a message about the past
		}
		return toInfo(appointment);
	}

	/** After the start time, or as soon as the patient was called. */
	@Transactional
	public AppointmentInfo complete(UUID id) {
		return toInfo(closeAfterStart(id, AppointmentStatus.COMPLETED));
	}

	@Transactional
	public AppointmentInfo markNoShow(UUID id) {
		return toInfo(closeAfterStart(id, AppointmentStatus.NO_SHOW));
	}

	@Transactional(readOnly = true)
	public AppointmentInfo get(UUID id) {
		return toInfo(require(id));
	}

	/** Dates are in the hospital's time zone, inclusive. Null filters match everything. */
	@Transactional(readOnly = true)
	public List<AppointmentInfo> list(LocalDate from, LocalDate to, UUID doctorId, UUID patientId,
			AppointmentStatus status) {
		if (to.isBefore(from) || from.plusDays(MAX_LIST_DAYS).isBefore(to.plusDays(1))) {
			throw new InvalidRequestException("The date range must cover 1 to " + MAX_LIST_DAYS + " days");
		}
		ZoneId zone = this.hospitals.current().timeZone();
		return this.appointments
			.search(from.atStartOfDay(zone).toInstant(), to.plusDays(1).atStartOfDay(zone).toInstant(), doctorId,
					patientId, status)
			.stream()
			.map(Appointments::toInfo)
			.toList();
	}

	@Transactional(readOnly = true)
	public List<UUID> idsOf(UUID patientId) {
		return this.appointments.findByPatientIdOrderByStartAt(patientId).stream().map(Appointment::getId).toList();
	}

	@Transactional(readOnly = true)
	public List<AppointmentInfo> upcomingOf(UUID patientId) {
		return this.appointments
			.findByPatientIdAndStatusAndStartAtAfterOrderByStartAt(patientId, AppointmentStatus.BOOKED,
					this.clock.instant())
			.stream()
			.map(Appointments::toInfo)
			.toList();
	}

	/** Booked ones from today on, including those whose time has come: the patient may still be waiting. */
	@Transactional(readOnly = true)
	public List<AppointmentInfo> currentOf(UUID patientId) {
		return this.appointments
			.findByPatientIdAndStatusAndStartAtGreaterThanEqualOrderByStartAt(patientId, AppointmentStatus.BOOKED,
					startOfToday())
			.stream()
			.map(Appointments::toInfo)
			.toList();
	}

	/** All others, latest first. */
	@Transactional(readOnly = true)
	public List<AppointmentInfo> pastOf(UUID patientId, int limit) {
		return this.appointments.findClosed(patientId, startOfToday(), Limit.of(limit))
			.stream()
			.map(Appointments::toInfo)
			.toList();
	}

	private Instant startOfToday() {
		ZoneId zone = this.hospitals.current().timeZone();
		return LocalDate.ofInstant(this.clock.instant(), zone).atStartOfDay(zone).toInstant();
	}

	private Slot requireFreeSlot(UUID doctorId, Instant startAt, UUID ignoredAppointment) {
		Slot slot = this.availability.scheduledSlotAt(doctorId, startAt)
			.orElseThrow(() -> new ConflictException("The doctor has no slot at this time"));
		if (this.appointments.existsOverlapping(doctorId, slot.startAt(), slot.endAt(), ignoredAppointment)) {
			throw new ConflictException("This slot is already booked");
		}
		return slot;
	}

	private Appointment closeAfterStart(UUID id, AppointmentStatus status) {
		Appointment appointment = transition(id, status);
		if (appointment.getStartAt().isAfter(this.clock.instant())
				&& !(status == AppointmentStatus.COMPLETED && wasCalled(id))) {
			throw new ConflictException("The appointment has not started yet");
		}
		record((status == AppointmentStatus.COMPLETED) ? AccessAction.COMPLETED : AccessAction.NO_SHOW, appointment);
		return appointment;
	}

	private boolean wasCalled(UUID id) {
		return this.queueTokens.findByAppointmentId(id).filter(token -> token.getCalledAt() != null).isPresent();
	}

	/** Moved within the day, the patient keeps the number and waits again. */
	private void leaveQueue(Appointment moved) {
		this.queueTokens.findByAppointmentId(moved.getId()).ifPresent(token -> {
			if (token.getDay().equals(LocalDate.ofInstant(moved.getStartAt(), this.hospitals.current().timeZone()))) {
				token.waitAgain();
			}
			else {
				this.queueTokens.delete(token);
			}
		});
	}

	private Appointment transition(UUID id, AppointmentStatus next) {
		Appointment appointment = require(id);
		if (!appointment.getStatus().canBecome(next)) {
			throw new ConflictException("An appointment that is " + appointment.getStatus() + " cannot become " + next);
		}
		appointment.changeStatus(next);
		return appointment;
	}

	private Appointment require(UUID id) {
		return this.appointments.findOneById(id).orElseThrow(() -> new ResourceNotFoundException("Appointment"));
	}

	private void save(Appointment appointment) {
		try {
			this.appointments.saveAndFlush(appointment);
		}
		catch (DataIntegrityViolationException ex) {
			throw new ConflictException("This slot is already booked");
		}
	}

	/** Null if the reminder time has passed: the confirmation just sent serves as the reminder. */
	private Instant reminderDue(Instant startAt) {
		Instant due = startAt.minus(this.reminderLead);
		return due.isAfter(this.clock.instant()) ? due : null;
	}

	private void record(AccessAction action, Appointment appointment) {
		this.trail.changed(action, AccessedRecord.appointment(appointment.getId(), appointment.getPatientId()));
	}

	private void publish(AppointmentEvent.Type type, Appointment appointment) {
		this.events.publishEvent(new AppointmentEvent(type, appointment.getId(), appointment.getHospitalId(),
				appointment.getPatientId(), appointment.getDoctorId(), appointment.getStartAt()));
	}

	private static String hash(BookingCommand command) {
		String content = command.patientId() + "|" + command.doctorId() + "|" + command.startAt();
		try {
			return HexFormat.of()
				.formatHex(MessageDigest.getInstance("SHA-256").digest(content.getBytes(StandardCharsets.UTF_8)));
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException(ex);
		}
	}

	private static AppointmentInfo toInfo(Appointment appointment) {
		return new AppointmentInfo(appointment.getId(), appointment.getPatientId(), appointment.getDoctorId(),
				appointment.getDepartmentId(), appointment.getStartAt(), appointment.getEndAt(),
				appointment.getStatus(), appointment.getSource(), appointment.getReason(),
				appointment.getCancelReason());
	}

	/** @param replayed the idempotency key was seen before and nothing new was booked */
	public record BookingResult(AppointmentInfo appointment, boolean replayed) {
	}

}
