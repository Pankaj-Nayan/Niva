package com.niva.backend.receptionist;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import com.niva.backend.notification.domain.Notification;
import com.niva.backend.notification.domain.NotificationRepository;
import com.niva.backend.receptionist.application.ReceptionistChat;
import com.niva.backend.receptionist.application.ServiceTokenIssuer;
import com.niva.backend.shared.i18n.Language;
import com.niva.backend.shared.security.Role;
import com.niva.backend.shared.tenancy.TenantContext;
import com.niva.backend.shared.tenancy.TenantContext.TenantScope;
import com.niva.backend.shared.privacy.Masks;
import com.niva.backend.support.IntegrationTest;
import com.niva.backend.support.TestFixtures;
import com.niva.backend.support.TestFixtures.Clinic;
import com.niva.backend.support.TestFixtures.Session;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Family members are reached through the number of a patient who agreed to it, within one hospital. */
@IntegrationTest
class FamilyMembersIntegrationTests {

	private static final String PATIENTS = "/api/v1/patients";

	private static final String MY_CARE = "/api/v1/my-care";

	private static final String TOOLS = "/api/v1/ai-tools";

	@Autowired
	private TestFixtures fixtures;

	@Autowired
	private ReceptionistChat chat;

	@Autowired
	private ServiceTokenIssuer tokens;

	@Autowired
	private NotificationRepository notifications;

	@Autowired
	private JdbcTemplate jdbc;

	private Clinic clinic;

	private String phone;

	private String holder;

	@BeforeEach
	void setUp() throws Exception {
		this.clinic = this.fixtures.clinic();
		this.phone = newPhone();
		this.holder = TestFixtures.read(this.fixtures
			.post(PATIENTS, this.clinic.receptionist(), "{\"fullName\":\"Meera Iyer\",\"phone\":\"%s\"}".formatted(this.phone))
			.andExpect(status().isCreated()), "$.id");
	}

	@Test
	void staffRegisterFamilyMembersWithConsent() throws Exception {
		addMember(this.clinic.receptionist(), this.holder, "Anu Iyer", "CHILD", null).andExpect(status().isBadRequest());
		addMember(this.clinic.receptionist(), this.holder, "Anu Iyer", "CHILD", false).andExpect(status().isBadRequest());
		String child = TestFixtures.read(addMember(this.clinic.receptionist(), this.holder, "Anu Iyer", "CHILD", true)
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.phone").isEmpty())
			.andExpect(jsonPath("$.contactPhone").value(this.phone))
			.andExpect(jsonPath("$.guardianId").value(this.holder))
			.andExpect(jsonPath("$.guardianName").value("Meera Iyer"))
			.andExpect(jsonPath("$.relationship").value("CHILD")), "$.id");
		assertThat(this.jdbc.queryForObject(
				"select count(*) from patients where id = uuid_to_bin(?) and family_consent_at is not null "
						+ "and family_consent_by is not null",
				Integer.class, child))
			.isEqualTo(1);

		// One level: family members of a family member are added to the holder of the number.
		addMember(this.clinic.receptionist(), child, "Ravi Iyer", "SIBLING", true).andExpect(status().isBadRequest());
		this.fixtures.get(PATIENTS + "/" + child + "/family", this.clinic.receptionist())
			.andExpect(jsonPath("$[*].fullName", contains("Meera Iyer", "Anu Iyer")));
		this.fixtures.post(PATIENTS + "/search", this.clinic.receptionist(),
				"{\"query\":\"%s\"}".formatted(this.phone.substring(3)))
			.andExpect(jsonPath("$.items[*].fullName", contains("Anu Iyer", "Meera Iyer")));

		// Messages about the child's appointment go to the number that reaches the child.
		String appointment = TestFixtures.read(this.fixtures
			.post("/api/v1/appointments", this.clinic.receptionist(),
					"{\"patientId\":\"%s\",\"doctorId\":\"%s\",\"startAt\":\"%s\"}".formatted(child,
							this.clinic.doctorId(), this.clinic.slot(2, "10:00")))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.patientPhone").value(Masks.phone(this.phone))), "$.id");
		assertThat(TenantContext.callAs(TenantScope.hospital(this.clinic.hospital().getId()),
				() -> this.notifications.findByReferenceIdOrderByCreatedAt(UUID.fromString(appointment))))
			.extracting(Notification::getRecipient)
			.containsExactly(this.phone);

		// The holder keeps a number; a family member who gets one leaves the family.
		this.fixtures.call(HttpMethod.PUT, PATIENTS + "/" + this.holder, this.clinic.receptionist(),
				"{\"fullName\":\"Meera Iyer\"}")
			.andExpect(status().isBadRequest());
		this.fixtures.call(HttpMethod.PUT, PATIENTS + "/" + child, this.clinic.receptionist(),
				"{\"fullName\":\"Anu Iyer\",\"dateOfBirth\":\"2015-04-01\"}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.guardianId").value(this.holder));
		String own = newPhone();
		this.fixtures.call(HttpMethod.PUT, PATIENTS + "/" + child, this.clinic.receptionist(),
				"{\"fullName\":\"Anu Iyer\",\"phone\":\"%s\"}".formatted(own))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.guardianId").isEmpty())
			.andExpect(jsonPath("$.contactPhone").value(own));
	}

	@Test
	void oneNumberReachesAFewOnly() throws Exception {
		for (int i = 0; i < 8; i++) {
			addMember(this.clinic.receptionist(), this.holder, "Member " + i, "OTHER", true)
				.andExpect(status().isCreated());
		}
		addMember(this.clinic.receptionist(), this.holder, "Member 8", "OTHER", true).andExpect(status().isConflict());
	}

	@Test
	void verifiedCallersAddAndBookForTheirFamily() throws Exception {
		Session stranger = patient(this.clinic, newPhone());
		this.fixtures.post(MY_CARE + "/family", stranger, memberJson("Anu Iyer", "CHILD", true))
			.andExpect(status().isBadRequest()); // nobody registered with the number yet

		Session caller = patient(this.clinic, this.phone);
		this.fixtures.post(MY_CARE + "/family", caller, memberJson("Anu Iyer", "CHILD", false))
			.andExpect(status().isBadRequest());
		String child = TestFixtures.read(this.fixtures.post(MY_CARE + "/family", caller, memberJson("Anu Iyer", "CHILD", true))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.relationship").value("CHILD")), "$.id");
		assertThat(this.jdbc.queryForObject("select count(*) from patients where id = uuid_to_bin(?) "
				+ "and family_consent_at is not null and family_consent_by is null", Integer.class, child))
			.isEqualTo(1);

		String id = TestFixtures.read(book(caller, child, this.clinic.slot(2, "10:00")).andExpect(status().isOk()), "$.id");
		book(caller, null, this.clinic.slot(2, "11:00")).andExpect(status().isOk());
		this.fixtures.get(MY_CARE + "/appointments", caller)
			.andExpect(jsonPath("$.patientName").value("Meera Iyer"))
			.andExpect(jsonPath("$.family[*].fullName", contains("Anu Iyer")))
			.andExpect(jsonPath("$.upcoming[*].patientName", contains("Anu Iyer", "Meera Iyer")));
		this.fixtures.get("/api/v1/appointments/" + id, this.clinic.receptionist())
			.andExpect(jsonPath("$.patientName").value("Anu Iyer"));

		// Somebody else's family doesn't exist for this caller.
		book(stranger, child, this.clinic.slot(2, "12:00")).andExpect(status().isNotFound());
		this.fixtures.post(MY_CARE + "/appointments/" + id + "/cancel", stranger, null).andExpect(status().isNotFound());
		this.fixtures.post(MY_CARE + "/appointments/" + id + "/cancel", caller, null).andExpect(status().isNoContent());
	}

	@Test
	void theAssistantSeesTheFamilyOfTheVerifiedNumberOnly() throws Exception {
		String child = TestFixtures.read(addMember(this.clinic.receptionist(), this.holder, "Anu Iyer", "CHILD", true), "$.id");
		UUID hospital = this.clinic.hospital().getId();
		UUID patientChat = TenantContext.callAs(TenantScope.hospital(hospital),
				() -> this.chat.startForPatient(this.phone, Language.ENGLISH).getId());
		Session tools = new Session(this.tokens.toolToken(hospital, patientChat), null);
		this.fixtures.post(TOOLS + "/patients/find-or-create", tools,
				"{\"fullName\":\"Meera\",\"phone\":\"%s\"}".formatted(this.phone))
			.andExpect(jsonPath("$.id").value(this.holder))
			.andExpect(jsonPath("$.family[0].id").value(child))
			.andExpect(jsonPath("$.family[0].relationship").value("CHILD"));
		this.fixtures.post(TOOLS + "/patients/family", tools, toolMemberJson(newPhone(), true))
			.andExpect(status().isBadRequest()); // not the verified number
		this.fixtures.post(TOOLS + "/patients/family", tools, toolMemberJson(this.phone, false))
			.andExpect(status().isBadRequest());
		String parent = TestFixtures.read(this.fixtures.post(TOOLS + "/patients/family", tools, toolMemberJson(this.phone, true))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.relationship").value("PARENT")), "$.id");
		this.fixtures.post(TOOLS + "/patients/family", tools, toolMemberJson(this.phone, true))
			.andExpect(jsonPath("$.id").value(parent)); // asked again for another appointment: no second record

		// In a staff chat, the receptionist on the phone records the consent.
		UUID receptionist = this.fixtures.user(Role.RECEPTIONIST, hospital).getId();
		UUID staffChat = TenantContext.callAs(TenantScope.hospital(hospital),
				() -> this.chat.start(receptionist, Language.ENGLISH).getId());
		String grandparent = TestFixtures.read(this.fixtures
			.post(TOOLS + "/patients/family", new Session(this.tokens.toolToken(hospital, staffChat), null),
					"{\"phone\":\"%s\",\"fullName\":\"Lakshmi Iyer\",\"relationship\":\"GRANDPARENT\",\"consent\":true}"
						.formatted(this.phone))
			.andExpect(status().isCreated()), "$.id");
		assertThat(this.jdbc.queryForObject(
				"select bin_to_uuid(family_consent_by) from patients where id = uuid_to_bin(?)", UUID.class, grandparent))
			.isEqualTo(receptionist);
	}

	@Test
	void familiesStayInTheirHospital() throws Exception {
		String child = TestFixtures.read(addMember(this.clinic.receptionist(), this.holder, "Anu Iyer", "CHILD", true), "$.id");
		Clinic other = this.fixtures.clinic();
		this.fixtures.get(PATIENTS + "/" + child + "/family", other.receptionist()).andExpect(status().isNotFound());
		addMember(other.receptionist(), this.holder, "Ravi", "CHILD", true).andExpect(status().isNotFound());
		this.fixtures.post(PATIENTS, other.receptionist(), "{\"fullName\":\"Meera\",\"phone\":\"%s\"}".formatted(this.phone))
			.andExpect(status().isCreated());
		this.fixtures.get(MY_CARE + "/appointments", patient(other, this.phone))
			.andExpect(jsonPath("$.patientName").value("Meera"))
			.andExpect(jsonPath("$.family.length()").value(0));
		book(patient(other, this.phone), child, other.slot(2, "10:00")).andExpect(status().isNotFound());

		// Doctors don't manage patients.
		addMember(this.clinic.doctor(), this.holder, "Ravi", "CHILD", true).andExpect(status().isForbidden());
		this.fixtures.get(PATIENTS + "/" + child + "/family", this.clinic.doctor()).andExpect(status().isForbidden());
	}

	@Test
	void erasingDataKeepsTheFamilyApart() throws Exception {
		String child = TestFixtures.read(addMember(this.clinic.receptionist(), this.holder, "Anu Iyer", "CHILD", true), "$.id");
		UUID hospital = this.clinic.hospital().getId();
		TenantContext.callAs(TenantScope.hospital(hospital), () -> this.chat.startForPatient(this.phone, Language.ENGLISH));
		this.fixtures.get(PATIENTS + "/" + child + "/export", this.clinic.admin())
			.andExpect(jsonPath("$.records.conversations.length()").value(0));
		this.fixtures.post(PATIENTS + "/" + child + "/anonymize", this.clinic.admin(), null)
			.andExpect(status().isNoContent());
		assertThat(this.jdbc.queryForObject("select count(*) from receptionist_sessions where hospital_id = uuid_to_bin(?) "
				+ "and verified_phone is not null", Integer.class, hospital.toString()))
			.isEqualTo(1); // the holder's conversation stays
		this.fixtures.get(PATIENTS + "/" + this.holder + "/family", this.clinic.receptionist())
			.andExpect(jsonPath("$[*].fullName", contains("Meera Iyer")));
	}

	private ResultActions addMember(Session as, String guardian, String name, String relationship, Boolean consent)
			throws Exception {
		return this.fixtures.post(PATIENTS + "/" + guardian + "/family", as, memberJson(name, relationship, consent));
	}

	private static String memberJson(String name, String relationship, Boolean consent) {
		return "{\"fullName\":\"%s\",\"relationship\":\"%s\"%s}".formatted(name, relationship,
				(consent != null) ? ",\"consent\":" + consent : "");
	}

	private static String toolMemberJson(String phone, boolean consent) {
		return "{\"phone\":\"%s\",\"fullName\":\"Gopal Iyer\",\"relationship\":\"PARENT\",\"consent\":%s}".formatted(phone,
				consent);
	}

	private ResultActions book(Session as, String patientId, Instant startAt) throws Exception {
		return this.fixtures.post(MY_CARE + "/appointments", as, "{%s\"doctorId\":\"%s\",\"startAt\":\"%s\"}".formatted(
				(patientId != null) ? "\"patientId\":\"" + patientId + "\"," : "", this.clinic.doctorId(), startAt));
	}

	private Session patient(Clinic at, String number) throws Exception {
		this.fixtures.call(HttpMethod.PUT, "/api/v1/receptionist/settings", at.admin(),
				"{\"enabled\":true,\"widgetEnabled\":true,\"language\":\"ENGLISH\",\"transcriptRetentionDays\":30}")
			.andExpect(status().isOk());
		UUID hospital = at.hospital().getId();
		UUID session = TenantContext.callAs(TenantScope.hospital(hospital),
				() -> this.chat.startForPatient(number, Language.ENGLISH).getId());
		return new Session(this.tokens.patientToken(hospital, session), null);
	}

	private static String newPhone() {
		return "+9193%08d".formatted(ThreadLocalRandom.current().nextInt(100_000_000));
	}

}
