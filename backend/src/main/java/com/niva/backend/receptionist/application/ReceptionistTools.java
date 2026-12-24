package com.niva.backend.receptionist.application;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.niva.backend.appointment.AppointmentInfo;
import com.niva.backend.appointment.AppointmentSource;
import com.niva.backend.appointment.AppointmentStatus;
import com.niva.backend.appointment.Appointments;
import com.niva.backend.appointment.Appointments.BookingResult;
import com.niva.backend.appointment.BookingCommand;
import com.niva.backend.department.DepartmentDirectory;
import com.niva.backend.department.DepartmentInfo;
import com.niva.backend.doctor.DoctorAvailability;
import com.niva.backend.doctor.DoctorDirectory;
import com.niva.backend.doctor.DoctorInfo;
import com.niva.backend.doctor.Slot;
import com.niva.backend.hospital.HospitalDirectory;
import com.niva.backend.hospital.HospitalInfo;
import com.niva.backend.knowledge.HospitalInformation;
import com.niva.backend.knowledge.HospitalInformation.InformationText;
import com.niva.backend.patient.PatientDirectory;
import com.niva.backend.patient.PatientDirectory.Family;
import com.niva.backend.patient.PatientDirectory.FindOrCreateResult;
import com.niva.backend.patient.PatientInfo;
import com.niva.backend.patient.Relationship;
import com.niva.backend.receptionist.application.AuditedTools.ToolCaller;
import com.niva.backend.receptionist.domain.Callback;
import com.niva.backend.receptionist.domain.ReceptionistSession;
import com.niva.backend.receptionist.domain.ReceptionistSessionRepository;
import com.niva.backend.receptionist.domain.SessionChannel;
import com.niva.backend.shared.web.InvalidRequestException;
import com.niva.backend.shared.web.ResourceNotFoundException;

import org.springframework.stereotype.Service;

/**
 * Everything an AI receptionist can do. Each tool delegates to the module that owns the data, so
 * the rules for staff apply here too. Changing an appointment additionally requires the phone
 * number it was booked with: a manipulated model can't touch appointments by guessing ids. In a
 * patient's own conversation, every number but the verified one is refused as well.
 */
@Service
public class ReceptionistTools {

	/** Enough choice for a conversation without flooding the model's context. */
	private static final int MAX_SLOTS = 40;

	private final AuditedTools tools;

	private final HospitalDirectory hospitals;

	private final DepartmentDirectory departments;

	private final DoctorDirectory doctors;

	private final DoctorAvailability availability;

	private final PatientDirectory patients;

	private final Appointments appointments;

	private final PatientBookings patientBookings;

	private final ReceptionistSessionRepository sessions;

	private final HospitalInformation information;

	private final Callbacks callbacks;

	ReceptionistTools(AuditedTools tools, HospitalDirectory hospitals, DepartmentDirectory departments,
			DoctorDirectory doctors, DoctorAvailability availability, PatientDirectory patients,
			Appointments appointments, PatientBookings patientBookings, ReceptionistSessionRepository sessions,
			HospitalInformation information, Callbacks callbacks) {
		this.tools = tools;
		this.hospitals = hospitals;
		this.departments = departments;
		this.doctors = doctors;
		this.availability = availability;
		this.patients = patients;
		this.appointments = appointments;
		this.patientBookings = patientBookings;
		this.sessions = sessions;
		this.information = information;
		this.callbacks = callbacks;
	}

	public HospitalInfo hospital(ToolCaller caller) {
		return this.tools.call(caller, "get_hospital", Map.of(), this.hospitals::current, HospitalInfo::slug);
	}

	public List<InformationText> information(ToolCaller caller) {
		return this.tools.call(caller, "find_information", Map.of(), this.information::all, ReceptionistTools::count);
	}

	public InformationText informationText(ToolCaller caller, UUID documentId) {
		return this.tools.call(caller, "read_information", arguments("documentId", documentId),
				() -> this.information.find(documentId).orElseThrow(() -> new ResourceNotFoundException("Document")),
				document -> "document " + document.id());
	}

	public Callback requestCallback(ToolCaller caller, String question) {
		return this.tools.call(caller, "request_callback", arguments("question", "***"),
				() -> {
					ReceptionistSession session = conversation(caller);
					if (session.getChannel() == SessionChannel.PATIENT) {
						requireVerified(session); // staff need a number to call back
					}
					return this.callbacks.request(session, question);
				}, callback -> "callback " + callback.getId());
	}

	public List<DepartmentInfo> departments(ToolCaller caller, String query) {
		return this.tools.call(caller, "find_departments", arguments("query", query),
				() -> this.departments.active()
					.stream()
					.filter(department -> matches(query, department.name(), department.description()))
					.toList(),
				ReceptionistTools::count);
	}

	public List<DoctorInfo> doctors(ToolCaller caller, UUID departmentId, String query) {
		return this.tools.call(caller, "find_doctors", arguments("departmentId", departmentId, "query", query),
				() -> this.doctors.active(departmentId)
					.stream()
					.filter(doctor -> matches(query, doctor.fullName(), doctor.specialization()))
					.toList(),
				ReceptionistTools::count);
	}

	public List<Slot> slots(ToolCaller caller, UUID doctorId, LocalDate from, LocalDate to) {
		return this.tools.call(caller, "get_slots", arguments("doctorId", doctorId, "from", from, "to", to),
				() -> this.availability.freeSlots(doctorId, from, to).stream().limit(MAX_SLOTS).toList(),
				ReceptionistTools::count);
	}

	public FindOrCreateResult findOrCreatePatient(ToolCaller caller, String fullName, String phone) {
		return this.tools.call(caller, "find_or_create_patient", arguments("fullName", "***", "phone", mask(phone)),
				() -> {
					ReceptionistSession session = requireMayUse(caller, phone);
					return this.patients.findOrCreate(fullName, phone, session.getLanguage());
				},
				result -> "patient " + result.patient().id() + (result.created() ? " created" : " found"));
	}

	/** The patient registered with the number and the family members it reaches. */
	public Optional<Family> family(ToolCaller caller, String phone) {
		requireMayUse(caller, phone);
		return this.patients.familyByPhone(phone);
	}

	/** Registers a family member reached through a registered number, whose holder agreed to it. */
	public PatientInfo addFamilyMember(ToolCaller caller, String phone, String fullName, Relationship relationship) {
		return this.tools.call(caller, "add_family_member",
				arguments("phone", mask(phone), "fullName", "***", "relationship", relationship), () -> {
					ReceptionistSession session = requireMayUse(caller, phone);
					Family family = this.patients.familyByPhone(phone)
						.orElseThrow(() -> new InvalidRequestException("Nobody is registered with this number yet"));
					Optional<PatientInfo> known = family.members()
						.stream()
						.skip(1)
						.filter(member -> sameName(member.fullName(), fullName))
						.findFirst();
					if (known.isPresent()) {
						return known.get(); // asked again, for another appointment
					}
					PatientInfo holder = family.holder();
					// In a staff chat, the receptionist on the phone with the caller records the consent.
					UUID consentBy = (session.getChannel() == SessionChannel.STAFF) ? session.getStartedBy() : null;
					return this.patients.addFamilyMember(holder.id(), fullName, relationship, null, session.getLanguage(),
							consentBy);
				}, member -> "patient " + member.id() + " created");
	}

	/** Of everybody the number reaches. */
	public List<AppointmentInfo> upcomingAppointments(ToolCaller caller, String phone) {
		return this.tools.call(caller, "find_appointments", arguments("phone", mask(phone)),
				() -> {
					requireMayUse(caller, phone);
					return this.patients.familyByPhone(phone)
						.map(family -> family.ids().stream().flatMap(id -> this.appointments.upcomingOf(id).stream())
							.sorted(Comparator.comparing(AppointmentInfo::startAt))
							.toList())
						.orElse(List.of());
				},
				ReceptionistTools::count);
	}

	public BookingResult book(ToolCaller caller, UUID patientId, UUID doctorId, Instant startAt, String reason,
			String idempotencyKey) {
		return this.tools.call(caller, "book_appointment",
				arguments("patientId", patientId, "doctorId", doctorId, "startAt", startAt, "idempotencyKey",
						idempotencyKey),
				() -> {
					boolean patient = requireMayBookFor(caller, patientId);
					BookingCommand command = new BookingCommand(patientId, doctorId, startAt, reason,
							AppointmentSource.AI_RECEPTIONIST, idempotencyKey, null);
					return patient ? this.patientBookings.book(command) : this.appointments.book(command);
				},
				result -> "appointment " + result.appointment().id() + (result.replayed() ? " replayed" : " booked"));
	}

	public AppointmentInfo reschedule(ToolCaller caller, UUID appointmentId, String phone, Instant startAt) {
		return this.tools.call(caller, "reschedule_appointment",
				arguments("appointmentId", appointmentId, "phone", mask(phone), "startAt", startAt), () -> {
					requireMayUse(caller, phone);
					requireBookedWith(appointmentId, phone);
					return this.appointments.reschedule(appointmentId, startAt);
				}, appointment -> "appointment " + appointment.id() + " moved");
	}

	public AppointmentInfo cancel(ToolCaller caller, UUID appointmentId, String phone, String reason) {
		return this.tools.call(caller, "cancel_appointment",
				arguments("appointmentId", appointmentId, "phone", mask(phone)), () -> {
					requireMayUse(caller, phone);
					requireBookedWith(appointmentId, phone);
					// Repeated after a lost answer, it must not report a failure: the first one worked.
					AppointmentInfo current = this.appointments.get(appointmentId);
					return (current.status() == AppointmentStatus.CANCELLED) ? current
							: this.appointments.cancel(appointmentId, reason);
				}, appointment -> "appointment " + appointment.id() + " cancelled");
	}

	/** Names for display next to the ids in an appointment. */
	public Map<UUID, DoctorInfo> doctorsOf(List<AppointmentInfo> found) {
		return this.doctors.findAll(found.stream().map(AppointmentInfo::doctorId).distinct().toList());
	}

	/**
	 * Patients on the website, WhatsApp or Telegram may use the number they verified and no other, whatever the model
	 * asks for. On Telegram, nobody has verified a number until the user shares it.
	 */
	private ReceptionistSession requireMayUse(ToolCaller caller, String phone) {
		ReceptionistSession session = conversation(caller);
		if (session.getChannel() == SessionChannel.PATIENT) {
			requireVerified(session);
			if (!this.patients.normalizePhone(phone).equals(session.getVerifiedPhone())) {
				throw new InvalidRequestException("This caller can only use the phone number they verified");
			}
		}
		return session;
	}

	/** @return whether the patient is writing, not staff */
	private boolean requireMayBookFor(ToolCaller caller, UUID patientId) {
		ReceptionistSession session = conversation(caller);
		if (session.getChannel() == SessionChannel.PATIENT) {
			requireVerified(session);
			if (this.patients.find(patientId)
				.filter(patient -> session.getVerifiedPhone().equals(patient.contactPhone()))
				.isEmpty()) {
				throw new ResourceNotFoundException("Patient");
			}
		}
		return session.getChannel() == SessionChannel.PATIENT;
	}

	private static void requireVerified(ReceptionistSession session) {
		if (session.getVerifiedPhone() == null) {
			throw new InvalidRequestException("The caller has not shared their phone number yet. Ask them to tap the "
					+ "button that shares it; until then, help only with general questions.");
		}
	}

	private ReceptionistSession conversation(ToolCaller caller) {
		return this.sessions.findOne(caller.sessionId())
			.orElseThrow(() -> new InvalidRequestException("There is no such conversation"));
	}

	private void requireBookedWith(UUID appointmentId, String phone) {
		UUID patientId = this.appointments.get(appointmentId).patientId();
		String number = this.patients.normalizePhone(phone);
		if (this.patients.find(patientId).filter(patient -> number.equals(patient.contactPhone())).isEmpty()) {
			throw new ResourceNotFoundException("Appointment");
		}
	}

	private static boolean sameName(String one, String other) {
		return normalized(one).equals(normalized(other));
	}

	private static String normalized(String name) {
		return String.join(" ", name.strip().toLowerCase(Locale.ROOT).split("\\s+"));
	}

	private static boolean matches(String query, String... texts) {
		if (query == null || query.isBlank()) {
			return true;
		}
		String needle = query.strip().toLowerCase(Locale.ROOT);
		for (String text : texts) {
			if (text != null && text.toLowerCase(Locale.ROOT).contains(needle)) {
				return true;
			}
		}
		return false;
	}

	private static String mask(String phone) {
		return (phone.length() > 4) ? "***" + phone.substring(phone.length() - 4) : "***";
	}

	private static String count(List<?> result) {
		return result.size() + " result(s)";
	}

	private static Map<String, String> arguments(Object... namesAndValues) {
		Map<String, String> arguments = new LinkedHashMap<>();
		for (int i = 0; i < namesAndValues.length; i += 2) {
			if (namesAndValues[i + 1] != null) {
				arguments.put((String) namesAndValues[i], namesAndValues[i + 1].toString());
			}
		}
		return arguments;
	}

}
