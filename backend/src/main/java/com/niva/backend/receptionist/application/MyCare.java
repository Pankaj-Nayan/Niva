package com.niva.backend.receptionist.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.niva.backend.appointment.AppointmentInfo;
import com.niva.backend.appointment.AppointmentSource;
import com.niva.backend.appointment.AppointmentStatus;
import com.niva.backend.appointment.Appointments;
import com.niva.backend.appointment.BookingCommand;
import com.niva.backend.appointment.DayQueue;
import com.niva.backend.appointment.QueueTicket;
import com.niva.backend.department.DepartmentDirectory;
import com.niva.backend.department.DepartmentInfo;
import com.niva.backend.doctor.DoctorAvailability;
import com.niva.backend.doctor.DoctorDirectory;
import com.niva.backend.doctor.DoctorInfo;
import com.niva.backend.doctor.Slot;
import com.niva.backend.hospital.HospitalDirectory;
import com.niva.backend.notification.SentMessages;
import com.niva.backend.notification.SentMessages.SentMessage;
import com.niva.backend.patient.PatientDirectory;
import com.niva.backend.patient.PatientInfo;
import com.niva.backend.receptionist.application.ReceptionistProperties.PatientChat;
import com.niva.backend.receptionist.domain.ReceptionistSession;
import com.niva.backend.shared.ratelimit.RateLimiter;
import com.niva.backend.shared.web.ConflictException;
import com.niva.backend.shared.web.InvalidRequestException;
import com.niva.backend.shared.web.ResourceNotFoundException;
import com.niva.backend.shared.web.TooManyRequestsException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.stereotype.Service;

/**
 * What patients can do with their own appointments without the assistant. The phone number they
 * verified identifies the patient. It is read from the session on every request and never taken from
 * the request, and appointments of anybody else look like ones that don't exist.
 */
@Service
public class MyCare {

	private static final Logger log = LoggerFactory.getLogger(MyCare.class);

	private static final int MAX_PAST = 20;

	private final ReceptionistChat chat;

	private final PatientDirectory patients;

	private final Appointments appointments;

	private final PatientBookings bookings;

	private final DayQueue queue;

	private final DoctorDirectory doctors;

	private final DoctorAvailability availability;

	private final DepartmentDirectory departments;

	private final HospitalDirectory hospitals;

	private final SentMessages sentMessages;

	private final RateLimiter rateLimiter;

	private final PatientChat limits;

	private final Clock clock;

	MyCare(ReceptionistChat chat, PatientDirectory patients, Appointments appointments, PatientBookings bookings,
			DayQueue queue, DoctorDirectory doctors, DoctorAvailability availability, DepartmentDirectory departments,
			HospitalDirectory hospitals, SentMessages sentMessages, RateLimiter rateLimiter, ReceptionistProperties properties, Clock clock) {
		this.chat = chat;
		this.patients = patients;
		this.appointments = appointments;
		this.bookings = bookings;
		this.queue = queue;
		this.doctors = doctors;
		this.availability = availability;
		this.departments = departments;
		this.hospitals = hospitals;
		this.sentMessages = sentMessages;
		this.rateLimiter = rateLimiter;
		this.limits = properties.patientChat();
		this.clock = clock;
	}

	public Overview overview(UUID sessionId) {
		ReceptionistSession session = access(sessionId);
		ZoneId zone = this.hospitals.current().timeZone();
		PatientInfo patient = this.patients.findByPhone(session.getVerifiedPhone()).orElse(null);
		if (patient == null) {
			return new Overview(null, zone, List.of(), List.of());
		}
		List<AppointmentInfo> current = this.appointments.currentOf(patient.id());
		List<AppointmentInfo> past = this.appointments.pastOf(patient.id(), MAX_PAST);
		Map<UUID, QueueTicket> tickets = ticketsOf(current, past, zone);
		Map<UUID, DoctorInfo> doctorsById = this.doctors
			.findAll(Stream.concat(current.stream(), past.stream()).map(AppointmentInfo::doctorId).distinct().toList());
		return new Overview(patient.fullName(), zone, view(current, doctorsById, tickets),
				view(past, doctorsById, tickets));
	}

	/** Messages from the hospital by appointment, the latest message first. */
	public Correspondence messages(UUID sessionId) {
		ReceptionistSession session = access(sessionId);
		ZoneId zone = this.hospitals.current().timeZone();
		List<AppointmentInfo> mine = this.patients.findByPhone(session.getVerifiedPhone())
			.map(patient -> Stream
				.concat(this.appointments.currentOf(patient.id()).stream(),
						this.appointments.pastOf(patient.id(), MAX_PAST).stream())
				.toList())
			.orElse(List.of());
		if (mine.isEmpty()) {
			return new Correspondence(zone, List.of());
		}
		Map<UUID, List<SentMessage>> messages = this.sentMessages.about(mine.stream().map(AppointmentInfo::id).toList())
			.stream()
			.collect(Collectors.groupingBy(SentMessage::appointmentId));
		Map<UUID, DoctorInfo> doctorsById = this.doctors
			.findAll(mine.stream().map(AppointmentInfo::doctorId).distinct().toList());
		return new Correspondence(zone,
				mine.stream()
					.filter(appointment -> messages.containsKey(appointment.id()))
					.map(appointment -> new AppointmentMessages(appointment,
							doctorsById.get(appointment.doctorId()).fullName(), messages.get(appointment.id())))
					.sorted(Comparator.comparing((AppointmentMessages about) -> about.messages().getLast().at())
						.reversed())
					.toList());
	}

	public List<DoctorChoice> doctors(UUID sessionId) {
		access(sessionId);
		List<DoctorInfo> active = this.doctors.active(null);
		Map<UUID, DepartmentInfo> departmentsById = this.departments
			.findAll(active.stream().map(DoctorInfo::departmentId).distinct().toList());
		return active.stream()
			.map(doctor -> new DoctorChoice(doctor.id(), doctor.fullName(), doctor.specialization(),
					departmentsById.get(doctor.departmentId()).name()))
			.toList();
	}

	public List<Slot> slots(UUID sessionId, UUID doctorId, LocalDate from, LocalDate to) {
		access(sessionId);
		return this.availability.freeSlots(doctorId, from, to);
	}

	/** @param fullName needed for the first appointment; ignored for a number that is registered already */
	public UUID book(UUID sessionId, UUID doctorId, Instant startAt, String fullName, String reason,
			String idempotencyKey) {
		ReceptionistSession session = change(sessionId);
		String phone = session.getVerifiedPhone();
		PatientInfo patient = this.patients.findByPhone(phone).orElse(null);
		if (patient == null) {
			if (fullName == null || fullName.isBlank()) {
				throw new InvalidRequestException("The patient's full name is needed for the first appointment");
			}
			patient = this.patients.findOrCreate(fullName, phone, session.getLanguage()).patient();
		}
		// The key is unique per hospital. With the session in it, nobody can meet the key of somebody else.
		String key = (idempotencyKey != null) ? "my-care:" + sessionId + ":" + idempotencyKey : null;
		UUID id = this.bookings
			.book(new BookingCommand(patient.id(), doctorId, startAt, reason, AppointmentSource.PATIENT, key, null))
			.appointment()
			.id();
		log.info("Patient session {} booked appointment {}", sessionId, id);
		return id;
	}

	public void reschedule(UUID sessionId, UUID appointmentId, Instant startAt) {
		requireOwnFuture(change(sessionId), appointmentId);
		this.appointments.reschedule(appointmentId, startAt);
		log.info("Patient session {} moved appointment {}", sessionId, appointmentId);
	}

	public void cancel(UUID sessionId, UUID appointmentId, String reason) {
		requireOwnFuture(change(sessionId), appointmentId);
		this.appointments.cancel(appointmentId, reason);
		log.info("Patient session {} cancelled appointment {}", sessionId, appointmentId);
	}

	private ReceptionistSession access(UUID sessionId) {
		if (!this.rateLimiter.tryAcquire("my-care:" + sessionId, this.limits.requestsPerMinute(),
				Duration.ofMinutes(1))) {
			throw new TooManyRequestsException();
		}
		return this.chat.requirePatientAccess(sessionId);
	}

	/** Counted per number: a new code gives a new session, but not more changes. */
	private ReceptionistSession change(UUID sessionId) {
		ReceptionistSession session = access(sessionId);
		if (!this.rateLimiter.tryAcquire("my-care-changes:" + Sha256.hex(session.getVerifiedPhone()),
				this.limits.changesPerHour(), Duration.ofHours(1))) {
			throw new TooManyRequestsException();
		}
		return session;
	}

	private void requireOwnFuture(ReceptionistSession session, UUID appointmentId) {
		UUID patientId = this.patients.findByPhone(session.getVerifiedPhone())
			.map(PatientInfo::id)
			.orElseThrow(() -> new ResourceNotFoundException("Appointment"));
		AppointmentInfo appointment = this.appointments.get(appointmentId);
		if (!appointment.patientId().equals(patientId)) {
			throw new ResourceNotFoundException("Appointment");
		}
		if (!appointment.startAt().isAfter(this.clock.instant())) {
			throw new ConflictException("The time of this appointment has passed. Ask the hospital.");
		}
	}

	/** Today's tokens of these appointments. */
	private Map<UUID, QueueTicket> ticketsOf(List<AppointmentInfo> current, List<AppointmentInfo> past, ZoneId zone) {
		LocalDate today = LocalDate.ofInstant(this.clock.instant(), zone);
		List<UUID> doctorIds = Stream.concat(current.stream(), past.stream())
			.filter(appointment -> LocalDate.ofInstant(appointment.startAt(), zone).equals(today))
			.filter(appointment -> appointment.status() == AppointmentStatus.BOOKED
					|| appointment.status() == AppointmentStatus.COMPLETED)
			.map(AppointmentInfo::doctorId)
			.distinct()
			.toList();
		Map<UUID, QueueTicket> tickets = new HashMap<>();
		doctorIds.forEach(id -> this.queue.today(id).forEach(ticket -> tickets.put(ticket.appointmentId(), ticket)));
		return tickets;
	}

	private static List<MyAppointment> view(List<AppointmentInfo> found, Map<UUID, DoctorInfo> doctors,
			Map<UUID, QueueTicket> tickets) {
		return found.stream()
			.map(appointment -> new MyAppointment(appointment, doctors.get(appointment.doctorId()).fullName(),
					tickets.get(appointment.id())))
			.toList();
	}

	/** @param patientName null if nobody is registered with the number yet */
	public record Overview(String patientName, ZoneId zone, List<MyAppointment> upcoming, List<MyAppointment> past) {

		@Override
		public String toString() {
			return "Overview[***]";
		}

	}

	/** @param ticket null unless the appointment is today */
	public record MyAppointment(AppointmentInfo appointment, String doctorName, QueueTicket ticket) {

		@Override
		public String toString() {
			return "MyAppointment[" + this.appointment.id() + "]";
		}

	}

	public record Correspondence(ZoneId zone, List<AppointmentMessages> appointments) {
	}

	/** @param messages oldest first, at least one */
	public record AppointmentMessages(AppointmentInfo appointment, String doctorName, List<SentMessage> messages) {

		@Override
		public String toString() {
			return "AppointmentMessages[" + this.appointment.id() + "]";
		}

	}

	public record DoctorChoice(UUID id, String name, String specialization, String department) {
	}

}
