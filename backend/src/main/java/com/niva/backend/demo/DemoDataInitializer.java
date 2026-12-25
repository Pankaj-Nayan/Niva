package com.niva.backend.demo;

import java.nio.ByteBuffer;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import com.niva.backend.shared.crypto.Encryption;
import com.niva.backend.shared.security.Role;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

/**
 * Creates the demo hospital at startup unless it exists. All people are made up, and all
 * addresses are under the reserved domain {@code .test}. The password of the demo accounts is
 * {@code niva.demo.password} (env {@code NIVA_DEMO_PASSWORD}); without one, a random password is
 * chosen and written to the log.
 * <p>
 * A demo hospital created by an older version gets only what it lacks and what later features need:
 * its assistant settings, the nurse account and, if it has no hospital information at all, the
 * approved texts. Nothing that exists is changed or deleted, and a text an admin deleted from a
 * hospital that still has others is not written again.
 */
@Component
@Profile("demo & !prod")
class DemoDataInitializer implements ApplicationRunner {

	static final String HOSPITAL_CODE = "demo";

	private static final String NURSE = "nurse@demo.test";

	private static final Logger log = LoggerFactory.getLogger(DemoDataInitializer.class);

	private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

	private static final Set<DayOfWeek> EVERY_DAY = EnumSet.allOf(DayOfWeek.class);

	private static final Set<DayOfWeek> WEEKDAYS = EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY);

	/**
	 * The approved texts the assistant answers questions about the hospital from. Made up: the phone
	 * numbers cannot be dialled. The mock model answers with the line that shares the most words with
	 * the question: only the visiting rules say "visiting hours", only the opening hours say "opening hours".
	 */
	static final List<Information> INFORMATION = List.of(new Information("Opening hours", "TIMINGS", """
			The opening hours of the outpatient departments are 09:00 to 13:00 and 14:00 to 18:00, every day.
			The emergency department is open day and night."""), new Information("Visiting rules", "VISITING", """
			Visiting hours are from 16:00 to 18:00 every day.
			At most two visitors per patient at a time."""), new Information("Fees", "FEES", """
			A consultation costs 500 rupees. The consultation fee is paid at the front desk.
			A follow-up within 7 days is free of charge.
			परामर्श शुल्क 500 रुपये है।
			ಸಮಾಲೋಚನೆ ಶುಲ್ಕ 500 ರೂಪಾಯಿ."""), new Information("Address and phone numbers", "OTHER", """
			The address of the hospital is 1 Sample Road, Demo Nagar, Bengaluru.
			The front desk phone number is +91-00000-00100, every day from 08:00 to 20:00.
			The emergency phone number is +91-00000-00112, day and night. In a life-threatening emergency, call 112."""),
			new Information("Departments", "OTHER", """
					The departments are General Medicine, Cardiology, Paediatrics and Orthopaedics.
					General Medicine sees fever, cough, colds, stomach problems and check-ups every day.
					Cardiology, Paediatrics and Orthopaedics see patients from Monday to Friday."""),
			new Information("Parking", "OTHER", """
					Free parking for cars and two-wheelers is behind the main building; enter from the back gate.
					Ambulances and drop-offs use the front entrance, where parking is not allowed."""),
			new Information("How to book an appointment", "OTHER", """
					To book an appointment, ask in this chat: say which doctor or department, pick a time and confirm.
					You can also book at the front desk or by phoning +91-00000-00100.
					Bring the confirmation message and any earlier reports to the appointment."""));

	private final JdbcClient jdbc;

	private final PasswordEncoder passwordEncoder;

	private final TransactionTemplate transaction;

	private final Encryption encryption;

	private final Clock clock;

	private final String configuredPassword;

	DemoDataInitializer(JdbcClient jdbc, PasswordEncoder passwordEncoder, PlatformTransactionManager transactionManager,
			Encryption encryption, Clock clock, @Value("${niva.demo.password:}") String configuredPassword) {
		this.jdbc = jdbc;
		this.passwordEncoder = passwordEncoder;
		this.transaction = new TransactionTemplate(transactionManager);
		this.encryption = encryption;
		this.clock = clock;
		this.configuredPassword = configuredPassword;
	}

	@Override
	public void run(ApplicationArguments args) {
		boolean configured = StringUtils.hasText(this.configuredPassword);
		String password = configured ? this.configuredPassword : UUID.randomUUID().toString();
		Optional<byte[]> existing = this.jdbc.sql("SELECT id FROM hospitals WHERE code = ?")
			.param(HOSPITAL_CODE)
			.query(byte[].class)
			.optional();
		if (existing.isPresent()) {
			List<String> added = this.transaction.execute(status -> new Completer(existing.get(), password).complete());
			if (added.isEmpty()) {
				log.info("The demo hospital already exists; nothing was changed");
			}
			else {
				log.info("The demo hospital already exists; added what it lacked: {}{}", String.join(", ", added),
						added.contains(NURSE)
								? (configured ? ". Log in with NIVA_DEMO_PASSWORD" : ". The nurse's password is " + password)
								: "");
			}
			return;
		}
		this.transaction.executeWithoutResult(status -> new Writer(password).write());
		log.info("Created the demo hospital. Log in as platform@demo.test, admin@demo.test, reception@demo.test, "
				+ "nurse@demo.test or doctor@demo.test with {}", configured ? "NIVA_DEMO_PASSWORD" : "password " + password);
	}

	/** Adds what later versions write for a new demo hospital, where an older one lacks it. */
	private final class Completer {

		private final byte[] hospital;

		private final String password;

		private final LocalDateTime now = utc(DemoDataInitializer.this.clock.instant());

		Completer(byte[] hospital, String password) {
			this.hospital = hospital;
			this.password = password;
		}

		/** @return what was added */
		List<String> complete() {
			List<String> added = new ArrayList<>();
			// Without a row, patients see no online chat (the fallback has the website chat off).
			if (DemoDataInitializer.this.jdbc.sql("""
					INSERT INTO receptionist_settings (id, hospital_id, enabled, widget_enabled, language,
					    transcript_retention_days, updated_at, version)
					SELECT ?, ?, TRUE, TRUE, 'ENGLISH', 30, ?, 0 FROM DUAL
					WHERE NOT EXISTS (SELECT 1 FROM receptionist_settings WHERE hospital_id = ?)""")
				.params(id(), this.hospital, this.now, this.hospital)
				.update() > 0) {
				added.add("assistant settings");
			}
			boolean nurse = DemoDataInitializer.this.jdbc.sql("SELECT COUNT(*) FROM identity_users WHERE email = ?")
				.param(NURSE)
				.query(Long.class)
				.single() > 0;
			if (!nurse) { // added with the care queue
				DemoDataInitializer.this.jdbc.sql("""
						INSERT INTO identity_users (id, hospital_id, email, password_hash, display_name, role, status,
						    created_at, updated_at, version)
						VALUES (?, ?, ?, ?, 'Asha Nair', ?, 'ACTIVE', ?, ?, 0)""")
					.params(id(), this.hospital, NURSE, DemoDataInitializer.this.passwordEncoder.encode(this.password),
							Role.NURSE.name(), this.now, this.now)
					.update();
				added.add(NURSE);
			}
			if (addInformation()) {
				added.add("hospital information");
			}
			return added;
		}

		/** Only into a hospital without any, signed by its admin. */
		private boolean addInformation() {
			long existing = DemoDataInitializer.this.jdbc
				.sql("SELECT COUNT(*) FROM knowledge_documents WHERE hospital_id = ?")
				.param(this.hospital)
				.query(Long.class)
				.single();
			if (existing > 0) {
				return false;
			}
			Optional<byte[]> admin = DemoDataInitializer.this.jdbc.sql("""
					SELECT id FROM identity_users WHERE hospital_id = ? AND role = ?
					ORDER BY email = 'admin@demo.test' DESC, created_at LIMIT 1""")
				.params(this.hospital, Role.HOSPITAL_ADMIN.name())
				.query(byte[].class)
				.optional();
			if (admin.isEmpty()) {
				log.warn("The demo hospital has no hospital information and no admin to sign it; none was added");
				return false;
			}
			for (Information text : INFORMATION) {
				DemoDataInitializer.this.jdbc.sql("""
						INSERT INTO knowledge_documents (id, hospital_id, title, topic, content, updated_by, created_at,
						    updated_at, version)
						VALUES (?, ?, ?, ?, ?, ?, ?, ?, 0)""")
					.params(id(), this.hospital, text.title(), text.topic(), text.content(), admin.get(), this.now,
							this.now)
					.update();
			}
			return true;
		}

	}

	/** Writes everything for one hospital. */
	private final class Writer {

		private final LocalDateTime now = utc(DemoDataInitializer.this.clock.instant());

		private final LocalDate today = LocalDate.ofInstant(DemoDataInitializer.this.clock.instant(), ZONE);

		private final byte[] hospital = id();

		private final String passwordHash;

		Writer(String password) {
			this.passwordHash = DemoDataInitializer.this.passwordEncoder.encode(password);
		}

		void write() {
			insert("hospitals (id, code, name, contact_email, status, time_zone, created_at, updated_at, version)",
					this.hospital, HOSPITAL_CODE, "Niva Demo Hospital", "contact@demo.test", "ACTIVE", ZONE.getId(),
					this.now, this.now, 0);
			insert("receptionist_settings (id, hospital_id, enabled, widget_enabled, language, transcript_retention_days, "
					+ "updated_at, version)", id(), this.hospital, true, true, "ENGLISH", 30, this.now, 0);
			user("platform@demo.test", "Platform Admin", Role.PLATFORM_ADMIN, null);
			byte[] admin = user("admin@demo.test", "Kavita Shetty", Role.HOSPITAL_ADMIN, this.hospital);
			INFORMATION.forEach(text -> information(admin, text));
			user("reception@demo.test", "Rohan Das", Role.RECEPTIONIST, this.hospital);
			user(NURSE, "Asha Nair", Role.NURSE, this.hospital);
			byte[] doctorLogin = user("doctor@demo.test", "Dr. Meera Rao", Role.DOCTOR, this.hospital);

			byte[] general = department("General Medicine", "Fever, cough, colds, stomach problems and check-ups");
			byte[] cardiology = department("Cardiology", "Heart, blood pressure and follow-up after a heart attack");
			byte[] paediatrics = department("Paediatrics", "Children up to 16 years, and vaccinations");
			byte[] orthopaedics = department("Orthopaedics", "Bones, joints, back pain and sports injuries");

			Doctor rao = doctor(general, doctorLogin, "Dr. Meera Rao", "General physician", 20, EVERY_DAY);
			Doctor nair = doctor(cardiology, null, "Dr. Arjun Nair", "Cardiologist", 30, WEEKDAYS);
			Doctor khan = doctor(paediatrics, null, "Dr. Sana Khan", "Paediatrician", 15, WEEKDAYS);
			doctor(orthopaedics, null, "Dr. Vikram Hegde", "Orthopaedic surgeon", 30, WEEKDAYS);

			List<byte[]> patients = Stream
				.of("Asha Verma", "Imran Sheikh", "Lakshmi Iyer", "Joseph D'Souza", "Priya Patil", "Harish Gowda")
				.map(this::patient)
				.toList();
			for (int day = -1; day <= 3; day++) {
				appointment(rao, patients.get(0), day, 1, "Fever since two days");
				appointment(rao, patients.get(1), day, 4, null);
				appointment(rao, patients.get(2), day, 13, "Blood test results");
				appointment(nair, patients.get(3), day, 2, "Follow-up");
				appointment(khan, patients.get(4), day, 5, "Vaccination");
			}
		}

		private byte[] user(String email, String name, Role role, byte[] hospitalId) {
			byte[] id = id();
			insert("identity_users (id, hospital_id, email, password_hash, display_name, role, status, created_at, "
					+ "updated_at, version)", id, hospitalId, email, this.passwordHash, name, role.name(), "ACTIVE",
					this.now, this.now, 0);
			return id;
		}

		private void information(byte[] author, Information text) {
			insert("knowledge_documents (id, hospital_id, title, topic, content, updated_by, created_at, updated_at, "
					+ "version)", id(), this.hospital, text.title(), text.topic(), text.content(), author, this.now,
					this.now, 0);
		}

		private byte[] department(String name, String description) {
			byte[] id = id();
			insert("departments (id, hospital_id, name, description, active, created_at, updated_at, version)", id,
					this.hospital, name, description, true, this.now, this.now, 0);
			return id;
		}

		/** Works 09:00 to 13:00 and 14:00 to 18:00 on the given days. */
		private Doctor doctor(byte[] department, byte[] userId, String name, String specialization, int minutes,
				Set<DayOfWeek> days) {
			byte[] id = id();
			insert("doctors (id, hospital_id, department_id, user_id, full_name, specialization, "
					+ "consultation_minutes, active, created_at, updated_at, version)", id, this.hospital, department,
					userId, name, specialization, minutes, true, this.now, this.now, 0);
			for (DayOfWeek day : days) {
				for (int startHour : new int[] { 9, 14 }) {
					insert("doctor_availability_rules (id, hospital_id, doctor_id, day_of_week, start_minute, end_minute)",
							id(), this.hospital, id, day.name(), startHour * 60, (startHour + 4) * 60);
				}
			}
			return new Doctor(id, department, minutes, days);
		}

		private int patientCount;

		private byte[] patient(String name) {
			byte[] id = id();
			insert("patients (id, hospital_id, full_name, phone, created_at, updated_at, version)", id, this.hospital,
					name, "+9190000000%02d".formatted(++this.patientCount), this.now, this.now, 0);
			return id;
		}

		/** Books the nth slot of the day. Slots in the past are completed. */
		private void appointment(Doctor doctor, byte[] patient, int inDays, int slot, String reason) {
			LocalDate day = this.today.plusDays(inDays);
			if (!doctor.days().contains(day.getDayOfWeek())) {
				return;
			}
			int perHalfDay = 240 / doctor.minutes();
			LocalTime time = LocalTime.of((slot < perHalfDay) ? 9 : 14, 0)
				.plusMinutes((long) (slot % perHalfDay) * doctor.minutes());
			LocalDateTime start = utc(day.atTime(time).atZone(ZONE).toInstant());
			LocalDateTime end = start.plusMinutes(doctor.minutes());
			insert("appointments (id, hospital_id, patient_id, doctor_id, department_id, start_at, end_at, status, "
					+ "source, reason, created_at, updated_at, version)", id(), this.hospital, patient, doctor.id(),
					doctor.department(), start, end, end.isBefore(this.now) ? "COMPLETED" : "BOOKED", "STAFF",
					(reason != null) ? DemoDataInitializer.this.encryption.encrypt(reason, "appointments.reason") : null,
					this.now, this.now, 0);
		}

		private void insert(String tableAndColumns, Object... values) {
			String placeholders = String.join(", ", Collections.nCopies(values.length, "?"));
			DemoDataInitializer.this.jdbc.sql("INSERT INTO " + tableAndColumns + " VALUES (" + placeholders + ")")
				.params(Arrays.asList(values))
				.update();
		}

	}

	record Information(String title, String topic, String content) {
	}

	private record Doctor(byte[] id, byte[] department, int minutes, Set<DayOfWeek> days) {
	}

	private static byte[] id() {
		UUID uuid = UUID.randomUUID();
		return ByteBuffer.allocate(16)
			.putLong(uuid.getMostSignificantBits())
			.putLong(uuid.getLeastSignificantBits())
			.array();
	}

	/** DATETIME columns hold UTC. */
	private static LocalDateTime utc(Instant instant) {
		return LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
	}

}
