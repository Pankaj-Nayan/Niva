package com.niva.backend.blood;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import com.niva.backend.receptionist.application.ReceptionistChat;
import com.niva.backend.receptionist.application.ServiceTokenIssuer;
import com.niva.backend.shared.i18n.Language;
import com.niva.backend.shared.privacy.Masks;
import com.niva.backend.shared.tenancy.TenantContext;
import com.niva.backend.shared.tenancy.TenantContext.TenantScope;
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
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Blood banks come from an imported source; a donor's number is only given out with the donor's consent, within
 * limits, and within one hospital.
 */
@IntegrationTest
class BloodFinderIntegrationTests {

	private static final String BLOOD = "/api/v1/blood";

	private static final String MY_BLOOD = "/api/v1/my-care/blood";

	@Autowired
	private TestFixtures fixtures;

	@Autowired
	private ReceptionistChat chat;

	@Autowired
	private ServiceTokenIssuer tokens;

	@Autowired
	private JdbcTemplate jdbc;

	private Clinic clinic;

	private LocalDate today;

	@BeforeEach
	void setUp() throws Exception {
		this.clinic = this.fixtures.clinic();
		this.today = LocalDate.now(ZoneId.of(this.clinic.hospital().getTimeZone()));
	}

	@Test
	void adminsImportBankListsThatAnyoneSees() throws Exception {
		importBanks(this.clinic.receptionist(), this.today).andExpect(status().isForbidden());
		importBanks(this.clinic.admin(), this.today.plusDays(1)).andExpect(status().isBadRequest());
		importBanks(this.clinic.admin(), this.today).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(2)));
		importBanks(this.clinic.admin(), this.today).andExpect(jsonPath("$", hasSize(2))); // replaced, not added

		this.fixtures.get(publicBanks(this.clinic), null)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[*].name", contains("City Blood Centre", "District Hospital Blood Bank")))
			.andExpect(jsonPath("$[0].source").value("State directory, test"))
			.andExpect(jsonPath("$[0].verifiedOn").value(this.today.toString()));
		this.fixtures.get(publicBanks(this.fixtures.clinic()), null).andExpect(jsonPath("$", hasSize(0)));
		this.fixtures.get("/api/v1/public/hospitals/no-such-hospital/blood-banks", null)
			.andExpect(status().isNotFound());
	}

	@Test
	void bankListsMayGiveThePositionOfABank() throws Exception {
		importBanks(this.clinic.admin(), this.today).andExpect(status().isOk());
		for (var banks : List.of(this.fixtures.get(publicBanks(this.clinic), null),
				this.fixtures.get(BLOOD + "/banks", this.clinic.receptionist()))) {
			banks.andExpect(jsonPath("$[1].name").value("District Hospital Blood Bank"))
				.andExpect(jsonPath("$[1].latitude").value(12.31))
				.andExpect(jsonPath("$[1].longitude").value(76.65))
				.andExpect(jsonPath("$[0].latitude").value(nullValue()));
		}
		this.fixtures.get(MY_BLOOD + "?bloodGroup=A_POSITIVE", patient(newPhone()))
			.andExpect(jsonPath("$.banks[1].latitude").value(12.31));

		importBankAt("12.31", "null").andExpect(status().isBadRequest()); // half a position
		importBankAt("91", "76.65").andExpect(status().isBadRequest());
		importBankAt("12.31", "-181").andExpect(status().isBadRequest());
		this.fixtures.get(publicBanks(this.clinic), null).andExpect(jsonPath("$", hasSize(2))); // the list stays
		importBankAt("12.31", "76.65").andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(1)));
	}

	@Test
	void callersGetANumberOnlyIfTheDonorAgreed() throws Exception {
		String phone = newPhone();
		registerByStaff("Ravi Kumar", phone, true, false).andExpect(status().isBadRequest()); // no consent
		String sharing = TestFixtures.read(registerByStaff("Ravi Kumar", phone, true, true)
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.self").value(false)), "$.id");
		String hidden = TestFixtures.read(registerByStaff("Sita Rao", newPhone(), false, true), "$.id");

		Session caller = patient(newPhone());
		this.fixtures.get(MY_BLOOD + "?bloodGroup=A_POSITIVE", caller)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.donors[*].firstName", contains("Ravi")))
			.andExpect(jsonPath("$.otherDonors").value(1))
			.andExpect(content().string(not(containsString(phone.substring(3)))))
			.andExpect(content().string(not(containsString("Kumar"))));
		this.fixtures.get(MY_BLOOD + "?bloodGroup=B_POSITIVE", caller).andExpect(jsonPath("$.donors", hasSize(0)));

		contact(caller, sharing).andExpect(status().isOk()).andExpect(jsonPath("$.phone").value(phone));
		contact(caller, hidden).andExpect(status().isNotFound());

		this.fixtures.get(BLOOD + "/donors", this.clinic.receptionist())
			.andExpect(jsonPath("$[?(@.id == '%s')].timesShared".formatted(sharing), contains(1)));
		this.fixtures.post(BLOOD + "/donors/" + sharing + "/withdraw", this.clinic.receptionist(), null)
			.andExpect(jsonPath("$.active").value(false));
		contact(caller, sharing).andExpect(status().isNotFound());
		this.fixtures.get(BLOOD + "/donors", this.clinic.doctor()).andExpect(status().isForbidden());
	}

	@Test
	void numbersAreGivenAFewTimesADayOnly() throws Exception {
		// One donor: three callers a day; asking again for the same one doesn't count.
		String donor = TestFixtures.read(registerByStaff("Ravi Kumar", newPhone(), true, true), "$.id");
		for (int i = 0; i < 3; i++) {
			Session caller = patient(newPhone());
			contact(caller, donor).andExpect(status().isOk());
			contact(caller, donor).andExpect(status().isOk());
		}
		contact(patient(newPhone()), donor).andExpect(status().isTooManyRequests());

		// One caller: five donors a day.
		Session caller = patient(newPhone());
		for (int i = 0; i < 5; i++) {
			contact(caller, TestFixtures.read(registerByStaff("Donor " + i, newPhone(), true, true), "$.id"))
				.andExpect(status().isOk());
		}
		contact(caller, TestFixtures.read(registerByStaff("Donor 5", newPhone(), true, true), "$.id"))
			.andExpect(status().isTooManyRequests());
	}

	@Test
	void callersRegisterThemselvesAndWithdraw() throws Exception {
		String phone = newPhone();
		Session donor = patient(phone);
		this.fixtures.get(MY_BLOOD + "/donor", donor).andExpect(jsonPath("$.registered").value(false));
		registerSelf(donor, false).andExpect(status().isBadRequest());
		registerSelf(donor, true).andExpect(status().isOk())
			.andExpect(jsonPath("$.registered").value(true))
			.andExpect(jsonPath("$.sharePhone").value(false));
		this.fixtures.get(MY_BLOOD + "?bloodGroup=O_NEGATIVE", donor).andExpect(jsonPath("$.otherDonors").value(0));
		this.fixtures.get(MY_BLOOD + "?bloodGroup=O_NEGATIVE&district=mysuru", patient(newPhone()))
			.andExpect(jsonPath("$.otherDonors").value(1));
		this.fixtures.get(BLOOD + "/donors?bloodGroup=O_NEGATIVE", this.clinic.admin())
			.andExpect(jsonPath("$[0].phone").value(Masks.phone(phone)))
			.andExpect(jsonPath("$[0].self").value(true));

		this.fixtures.post(MY_BLOOD + "/donor/withdraw", donor, null).andExpect(status().isNoContent());
		this.fixtures.get(MY_BLOOD + "/donor", donor).andExpect(jsonPath("$.registered").value(false));
		this.fixtures.get(MY_BLOOD + "?bloodGroup=O_NEGATIVE", patient(newPhone()))
			.andExpect(jsonPath("$.otherDonors").value(0));
	}

	@Test
	void staffSeeDonorNumbersMaskedAndEveryViewAndRevealIsLogged() throws Exception {
		String phone = newPhone();
		String donor = TestFixtures.read(registerByStaff("Ravi Kumar", phone, true, true)
			.andExpect(jsonPath("$.phone").value(phone)), "$.id"); // the receptionist just typed it
		this.fixtures.get(BLOOD + "/donors", this.clinic.receptionist())
			.andExpect(jsonPath("$[?(@.id == '%s')].phone".formatted(donor), contains(Masks.phone(phone))))
			.andExpect(content().string(not(containsString(phone.substring(3)))));
		this.fixtures.post(BLOOD + "/donors/" + donor + "/withdraw", this.clinic.receptionist(), null)
			.andExpect(jsonPath("$.phone").value(Masks.phone(phone)));

		String reveal = BLOOD + "/donors/" + donor + "/reveal";
		this.fixtures.post(reveal, this.clinic.receptionist(), "{}").andExpect(status().isBadRequest());
		this.fixtures.post(reveal, this.clinic.doctor(), "{\"reason\":\"CALLING_PATIENT\"}")
			.andExpect(status().isForbidden());
		this.fixtures.post(reveal, this.fixtures.clinic().receptionist(), "{\"reason\":\"CALLING_PATIENT\"}")
			.andExpect(status().isNotFound());
		this.fixtures.post(reveal, this.clinic.receptionist(), "{\"reason\":\"CALLING_PATIENT\"}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.phone").value(phone));

		this.fixtures.get("/api/v1/access-log?action=VIEWED", this.clinic.admin())
			.andExpect(jsonPath("$.items[?(@.recordId == '%s')].recordType".formatted(donor), contains("DONOR")));
		this.fixtures.get("/api/v1/access-log?action=REVEALED&reason=CALLING_PATIENT", this.clinic.admin())
			.andExpect(jsonPath("$.items[0].recordId").value(donor))
			.andExpect(jsonPath("$.items[0].recordType").value("DONOR"));
	}

	@Test
	void otherHospitalsSeeNoneOfTheDonors() throws Exception {
		String donor = TestFixtures.read(registerByStaff("Ravi Kumar", newPhone(), true, true), "$.id");
		Clinic other = this.fixtures.clinic();
		this.fixtures.get(BLOOD + "/donors", other.receptionist()).andExpect(jsonPath("$", hasSize(0)));
		this.fixtures.post(BLOOD + "/donors/" + donor + "/withdraw", other.receptionist(), null)
			.andExpect(status().isNotFound());
		Session stranger = patient(other, newPhone());
		this.fixtures.get(MY_BLOOD + "?bloodGroup=A_POSITIVE", stranger).andExpect(jsonPath("$.donors", hasSize(0)));
		contact(stranger, donor).andExpect(status().isNotFound());
	}

	@Test
	void donorsAreInTheirPatientsExportAndErasedWithIt() throws Exception {
		String phone = newPhone();
		String donor = TestFixtures.read(registerByStaff("Ravi Kumar", phone, true, true), "$.id");
		Clinic other = this.fixtures.clinic();
		String elsewhere = TestFixtures.read(registerByStaff(other, "Ravi Kumar", phone, true, true), "$.id");
		contact(patient(newPhone()), donor).andExpect(status().isOk()); // his number was given once
		String otherDonor = TestFixtures.read(registerByStaff("Sita Rao", newPhone(), true, true), "$.id");
		contact(patient(phone), otherDonor).andExpect(status().isOk()); // and he got a donor's number once

		String path = "/api/v1/patients/" + TestFixtures.read(this.fixtures
			.post("/api/v1/patients", this.clinic.receptionist(),
					"{\"fullName\":\"Ravi Kumar\",\"phone\":\"" + phone + "\"}")
			.andExpect(status().isCreated()), "$.id");
		this.fixtures.get(path + "/export", this.clinic.admin())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.records.bloodFinder", hasSize(1)))
			.andExpect(jsonPath("$.records.bloodFinder[0].asDonor.fullName").value("Ravi Kumar"))
			.andExpect(jsonPath("$.records.bloodFinder[0].asDonor.bloodGroup").value("A_POSITIVE"))
			.andExpect(jsonPath("$.records.bloodFinder[0].asDonor.consentRecordedByStaff").value(true))
			.andExpect(jsonPath("$.records.bloodFinder[0].asDonor.numberGivenAt", hasSize(1)))
			.andExpect(jsonPath("$.records.bloodFinder[0].donorNumbersReceivedAt", hasSize(1)))
			.andExpect(content().string(not(containsString("Sita"))));

		this.fixtures.post(path + "/anonymize", this.clinic.admin(), null).andExpect(status().isNoContent());
		this.fixtures.get(BLOOD + "/donors", this.clinic.receptionist())
			.andExpect(jsonPath("$[?(@.id == '%s')]".formatted(donor), hasSize(0)))
			.andExpect(jsonPath("$[?(@.id == '%s')].timesShared".formatted(otherDonor), contains(1)));
		assertThat(this.jdbc.queryForObject("select count(*) from blood_contact_reveals where requester_hash = ?",
				Integer.class, BloodFinder.sha256(phone)))
			.as("the record of the number he got no longer leads to him")
			.isZero();
		this.fixtures.get(BLOOD + "/donors", other.receptionist())
			.andExpect(jsonPath("$[?(@.id == '%s')]".formatted(elsewhere), hasSize(1))); // another hospital's donor
	}

	@Test
	void patientsWhoNeverUsedItExportNothingFromIt() throws Exception {
		String path = "/api/v1/patients/" + TestFixtures.read(this.fixtures
			.post("/api/v1/patients", this.clinic.receptionist(),
					"{\"fullName\":\"Asha Nair\",\"phone\":\"" + newPhone() + "\"}")
			.andExpect(status().isCreated()), "$.id");
		this.fixtures.get(path + "/export", this.clinic.admin()).andExpect(jsonPath("$.records.bloodFinder", hasSize(0)));
		this.fixtures.post(path + "/anonymize", this.clinic.admin(), null).andExpect(status().isNoContent());
	}

	private ResultActions importBanks(Session as, LocalDate verifiedOn) throws Exception {
		return this.fixtures.call(HttpMethod.PUT, BLOOD + "/banks", as, """
				{"source":"State directory, test","banks":[
				{"name":"District Hospital Blood Bank","address":"MG Road","district":"Mysuru","phone":"0821 000000",\
				"openAllDay":true,"latitude":12.31,"longitude":76.65,"verifiedOn":"%s"},
				{"name":"City Blood Centre","address":"Station Road","district":"Mandya","openAllDay":false,\
				"verifiedOn":"%s"}]}""".formatted(verifiedOn, verifiedOn));
	}

	private ResultActions importBankAt(String latitude, String longitude) throws Exception {
		return this.fixtures.call(HttpMethod.PUT, BLOOD + "/banks", this.clinic.admin(), """
				{"source":"State directory, test","banks":[{"name":"City Blood Centre","address":"Station Road",\
				"district":"Mandya","openAllDay":false,"latitude":%s,"longitude":%s,"verifiedOn":"%s"}]}"""
			.formatted(latitude, longitude, this.today));
	}

	private ResultActions registerByStaff(String name, String phone, boolean sharePhone, boolean consent)
			throws Exception {
		return registerByStaff(this.clinic, name, phone, sharePhone, consent);
	}

	private ResultActions registerByStaff(Clinic at, String name, String phone, boolean sharePhone, boolean consent)
			throws Exception {
		return this.fixtures.post(BLOOD + "/donors", at.receptionist(), """
				{"fullName":"%s","phone":"%s","bloodGroup":"A_POSITIVE","district":"Mysuru","sharePhone":%s,\
				"consent":%s}""".formatted(name, phone, sharePhone, consent));
	}

	private ResultActions registerSelf(Session as, boolean consent) throws Exception {
		return this.fixtures.call(HttpMethod.PUT, MY_BLOOD + "/donor", as, """
				{"fullName":"Anil Shetty","bloodGroup":"O_NEGATIVE","district":"Mysuru","sharePhone":false,\
				"consent":%s}""".formatted(consent));
	}

	private ResultActions contact(Session as, String donorId) throws Exception {
		return this.fixtures.post(MY_BLOOD + "/donors/" + donorId + "/contact", as, null);
	}

	private static String publicBanks(Clinic at) {
		return "/api/v1/public/hospitals/" + at.hospital().getCode() + "/blood-banks";
	}

	private Session patient(String number) throws Exception {
		return patient(this.clinic, number);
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
		return "+9195%08d".formatted(ThreadLocalRandom.current().nextInt(100_000_000));
	}

}
