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
import java.util.Optional;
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
import com.niva.backend.blood.BloodFinder;
import com.niva.backend.blood.BloodFinder.Donor;
import com.niva.backend.blood.BloodFinder.NewDonor;
import com.niva.backend.blood.BloodFinder.Search;
import com.niva.backend.blood.BloodGroup;
import com.niva.backend.department.DepartmentDirectory;
import com.niva.backend.department.DepartmentInfo;
import com.niva.backend.doctor.DoctorAvailability;
import com.niva.backend.doctor.DoctorDirectory;
import com.niva.backend.doctor.DoctorInfo;
import com.niva.backend.doctor.Slot;
import com.niva.backend.hospital.HospitalDirectory;
import com.niva.backend.medicine.MedicineReminders;
import com.niva.backend.medicine.MedicineReminders.Reminder;
import com.niva.backend.medicine.MedicineReminders.Today;
import com.niva.backend.notification.SentMessages;
import com.niva.backend.notification.WhatsAppOptIns;
import com.niva.backend.notification.SentMessages.SentMessage;
import com.niva.backend.patient.PatientDirectory;
import com.niva.backend.patient.PatientDirectory.Family;
import com.niva.backend.patient.PatientInfo;
import com.niva.backend.patient.Relationship;
import com.niva.backend.receptionist.application.ReceptionistProperties.PatientChat;
import com.niva.backend.receptionist.domain.ReceptionistSession;
import com.niva.backend.shared.privacy.Masks;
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

	private final MedicineReminders medicines;

	private final BloodFinder blood;

	private final WhatsAppOptIns whatsApp;

	private final PatientChat limits;

	private final Clock clock;

	MyCare(ReceptionistChat chat, PatientDirectory patients, Appointments appointments, PatientBookings bookings,
			DayQueue queue, DoctorDirectory doctors, DoctorAvailability availability, DepartmentDirectory departments,
			HospitalDirectory hospitals, SentMessages sentMessages, RateLimiter rateLimiter, MedicineReminders medicines,
			BloodFinder blood, WhatsAppOptIns whatsApp, ReceptionistProperties properties, Clock clock) {
		this.whatsApp = whatsApp;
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
		this.medicines = medicines;
		this.blood = blood;
		this.limits = properties.patientChat();
		this.clock = clock;
	}

	public Overview overview(UUID sessionId) {
		ReceptionistSession session = access(sessionId);
		ZoneId zone = this.hospitals.current().timeZone();
		Family family = this.patients.familyByPhone(session.getVerifiedPhone()).orElse(null);
		if (family == null) {
			return new Overview(null, Masks.phone(session.getVerifiedPhone()), zone, List.of(), List.of(), List.of());
		}
		List<AppointmentInfo> current = family.ids()
			.stream()
			.flatMap(id -> this.appointments.currentOf(id).stream())
			.sorted(Comparator.comparing(AppointmentInfo::startAt))
			.toList();
		List<AppointmentInfo> past = family.ids()
			.stream()
			.flatMap(id -> this.appointments.pastOf(id, MAX_PAST).stream())
			.sorted(Comparator.comparing(AppointmentInfo::startAt).reversed())
			.limit(MAX_PAST)
			.toList();
		Map<UUID, QueueTicket> tickets = ticketsOf(current, past, zone);
		Map<UUID, DoctorInfo> doctorsById = this.doctors
			.findAll(Stream.concat(current.stream(), past.stream()).map(AppointmentInfo::doctorId).distinct().toList());
		return new Overview(family.holder().fullName(), Masks.phone(session.getVerifiedPhone()), zone,
				view(current, doctorsById, tickets, family), view(past, doctorsById, tickets, family),
				family.members().subList(1, family.members().size()));
	}

	/** Messages from the hospital by appointment, the latest message first. */
	public Correspondence messages(UUID sessionId) {
		ReceptionistSession session = access(sessionId);
		ZoneId zone = this.hospitals.current().timeZone();
		List<AppointmentInfo> mine = this.patients.familyByPhone(session.getVerifiedPhone())
			.map(family -> family.ids()
				.stream()
				.flatMap(id -> Stream.concat(this.appointments.currentOf(id).stream(),
						this.appointments.pastOf(id, MAX_PAST).stream()))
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

	/**
	 * @param patientId one of the family the number reaches; null for the holder of the number
	 * @param fullName needed for the first appointment; ignored for a number that is registered already
	 */
	public UUID book(UUID sessionId, UUID patientId, UUID doctorId, Instant startAt, String fullName, String reason,
			String idempotencyKey) {
		ReceptionistSession session = change(sessionId);
		String phone = session.getVerifiedPhone();
		Family family = this.patients.familyByPhone(phone).orElse(null);
		PatientInfo patient = (family != null) ? family.holder() : null;
		if (patientId != null) {
			patient = Optional.ofNullable(family)
				.flatMap(found -> found.member(patientId))
				.orElseThrow(() -> new ResourceNotFoundException("Patient"));
		}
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

	/**
	 * Registers a family member reached through the verified number. The caller agrees to it by verifying the number
	 * and asking; the consent is recorded with the member.
	 */
	public PatientInfo addFamilyMember(UUID sessionId, String fullName, Relationship relationship, LocalDate dateOfBirth) {
		ReceptionistSession session = change(sessionId);
		PatientInfo holder = this.patients.findByPhone(session.getVerifiedPhone())
			.orElseThrow(() -> new InvalidRequestException("Book your own first appointment, then add your family"));
		PatientInfo member = this.patients.addFamilyMember(holder.id(), fullName, relationship, dateOfBirth,
				session.getLanguage(), null);
		log.info("Patient session {} added family member {}", sessionId, member.id());
		return member;
	}

	/** Today's medicine reminders of the family the number reaches, as staff entered them. */
	public MyMedicines medicines(UUID sessionId) {
		ReceptionistSession session = access(sessionId);
		Family family = this.patients.familyByPhone(session.getVerifiedPhone()).orElse(null);
		if (family == null) {
			return new MyMedicines(this.hospitals.current().timeZone(), List.of(), Map.of());
		}
		Today today = this.medicines.today(family.ids());
		Map<UUID, String> names = new HashMap<>();
		family.members().forEach(member -> names.put(member.id(), member.fullName()));
		return new MyMedicines(today.zone(), today.reminders(), names);
	}

	/** Marks a dose of a reminder of the family as taken. */
	public void medicineTaken(UUID sessionId, UUID reminderId, Instant dueAt) {
		ReceptionistSession session = access(sessionId);
		List<UUID> family = this.patients.familyByPhone(session.getVerifiedPhone())
			.map(Family::ids)
			.orElse(List.of());
		this.medicines.taken(reminderId, family, dueAt);
	}

	/** Blood banks and donors of a group, apart from the caller. */
	public Search bloodSearch(UUID sessionId, BloodGroup group, String district) {
		ReceptionistSession session = access(sessionId);
		return this.blood.search(group, district, session.getVerifiedPhone());
	}

	/** A donor's number, if the donor agreed to share it. */
	public String bloodDonorContact(UUID sessionId, UUID donorId) {
		ReceptionistSession session = access(sessionId);
		return this.blood.contact(donorId, session.getVerifiedPhone());
	}

	public Optional<Donor> myDonorRegistration(UUID sessionId) {
		return this.blood.donorOf(access(sessionId).getVerifiedPhone());
	}

	/** The caller registers as a donor with the verified number, or changes the details. */
	public Donor registerAsDonor(UUID sessionId, String fullName, BloodGroup group, String district,
			boolean sharePhone) {
		ReceptionistSession session = change(sessionId);
		return this.blood.registerSelf(session.getVerifiedPhone(),
				new NewDonor(fullName, null, group, district, sharePhone));
	}

	public void withdrawAsDonor(UUID sessionId) {
		this.blood.withdrawSelf(access(sessionId).getVerifiedPhone());
	}

	/** Whether the hospital offers WhatsApp, and whether the verified number gets its messages there. */
	public WhatsAppChoice whatsApp(UUID sessionId) {
		String phone = access(sessionId).getVerifiedPhone();
		return new WhatsAppChoice(this.whatsApp.isOffered(), this.whatsApp.isOptedIn(phone));
	}

	/** The holder of the verified number agrees to get the hospital's messages on WhatsApp, or stops. */
	public WhatsAppChoice chooseWhatsApp(UUID sessionId, boolean optIn) {
		String phone = change(sessionId).getVerifiedPhone();
		if (optIn) {
			this.whatsApp.optIn(phone);
		}
		else {
			this.whatsApp.optOut(phone);
		}
		log.info("Patient session {} chose {} for WhatsApp messages", sessionId, optIn ? "yes" : "no");
		return whatsApp(sessionId);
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
		Family family = this.patients.familyByPhone(session.getVerifiedPhone())
			.orElseThrow(() -> new ResourceNotFoundException("Appointment"));
		AppointmentInfo appointment = this.appointments.get(appointmentId);
		if (family.member(appointment.patientId()).isEmpty()) {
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
			Map<UUID, QueueTicket> tickets, Family family) {
		return found.stream()
			.map(appointment -> new MyAppointment(appointment, doctors.get(appointment.doctorId()).fullName(),
					tickets.get(appointment.id()),
					family.member(appointment.patientId()).map(PatientInfo::fullName).orElse(null)))
			.toList();
	}

	/**
	 * @param patientName null if nobody is registered with the number yet
	 * @param family family members the number reaches, without the patient
	 */
	public record Overview(String patientName, String maskedPhone, ZoneId zone, List<MyAppointment> upcoming, List<MyAppointment> past,
			List<PatientInfo> family) {

		@Override
		public String toString() {
			return "Overview[***]";
		}

	}

	/** @param ticket null unless the appointment is today */
	/** @param patientName whom it is for: the patient or a family member */
	public record MyAppointment(AppointmentInfo appointment, String doctorName, QueueTicket ticket, String patientName) {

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

	/** @param names of the patients the reminders are for */
	public record MyMedicines(ZoneId zone, List<Reminder> reminders, Map<UUID, String> names) {

		@Override
		public String toString() {
			return "MyMedicines[" + this.reminders.size() + "]";
		}

	}

	public record WhatsAppChoice(boolean offered, boolean optedIn) {
	}

}
