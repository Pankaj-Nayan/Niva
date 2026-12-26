package com.niva.backend.receptionist.web;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.niva.backend.appointment.AppointmentInfo;
import com.niva.backend.appointment.AppointmentStatus;
import com.niva.backend.appointment.QueueStatus;
import com.niva.backend.appointment.QueueTicket;
import com.niva.backend.notification.NotificationChannel;
import com.niva.backend.notification.SentMessages.SentMessage;
import com.niva.backend.notification.SentMessages;
import com.niva.backend.blood.BloodFinder.Donor;
import com.niva.backend.blood.BloodFinder.Search;
import com.niva.backend.blood.BloodGroup;
import com.niva.backend.medicine.MedicineReminders.Reminder;
import com.niva.backend.patient.PatientInfo;
import com.niva.backend.patient.Relationship;
import com.niva.backend.receptionist.application.MyCare.AppointmentMessages;
import com.niva.backend.receptionist.application.MyCare.Correspondence;
import com.niva.backend.receptionist.application.MyCare.DoctorChoice;
import com.niva.backend.receptionist.application.MyCare.MyAppointment;
import com.niva.backend.receptionist.application.MyCare.MyMedicines;
import com.niva.backend.receptionist.application.MyCare.Overview;
import com.niva.backend.receptionist.application.MyCare;
import com.niva.backend.receptionist.application.MyCare.WhatsAppChoice;
import com.niva.backend.shared.privacy.PersonalData;
import com.niva.backend.shared.security.ServiceTokens;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Guarded by the same security filter chain as the patient chat, see {@code SecurityConfig}. */
@RestController
@RequestMapping("/api/v1/my-care")
@Tag(name = "My Care", description = "A patient's own appointments. Needs the token from the phone verification of the "
		+ "patient chat, and works until that conversation ends (then 409). Appointments of others don't exist here.")
class MyCareController {

	private final MyCare myCare;

	MyCareController(MyCare myCare) {
		this.myCare = myCare;
	}

	@Operation(summary = "List my appointments", description = "Upcoming ones from today on, with a queue token on the "
			+ "day; and the latest 20 others.")
	@GetMapping("/appointments")
	MyCareResponse appointments(@AuthenticationPrincipal Jwt jwt) {
		return MyCareResponse.from(this.myCare.overview(sessionId(jwt)));
	}

	@Operation(summary = "List what the hospital sent me", description = "Confirmations and reminders, grouped by "
			+ "appointment. The texts aren't kept; the time and status of an appointment are its current ones.")
	@GetMapping("/messages")
	MyMessagesResponse messages(@AuthenticationPrincipal Jwt jwt) {
		return MyMessagesResponse.from(this.myCare.messages(sessionId(jwt)));
	}

	@Operation(summary = "List doctors that can be booked")
	@GetMapping("/doctors")
	List<DoctorChoice> doctors(@AuthenticationPrincipal Jwt jwt) {
		return this.myCare.doctors(sessionId(jwt));
	}

	@Operation(summary = "List free times of a doctor", description = "Dates are in the hospital's time zone, "
			+ "inclusive, at most 31 days.")
	@GetMapping("/doctors/{id}/slots")
	List<FreeTimeResponse> slots(@PathVariable UUID id, @RequestParam LocalDate from, @RequestParam LocalDate to,
			@AuthenticationPrincipal Jwt jwt) {
		return this.myCare.slots(sessionId(jwt), id, from, to)
			.stream()
			.map(slot -> new FreeTimeResponse(slot.startAt()))
			.toList();
	}

	@Operation(summary = "Book an appointment for myself or my family", description = "With an Idempotency-Key, "
			+ "repeating the request returns the first booking. 409 if the time is taken or 5 appointments are booked "
			+ "already.")
	@PostMapping("/appointments")
	BookedResponse book(@Valid @RequestBody BookMyAppointmentRequest request,
			@RequestHeader(name = "Idempotency-Key", required = false) @Size(max = 40) @Pattern(
					regexp = "[A-Za-z0-9._:-]+") String idempotencyKey,
			@AuthenticationPrincipal Jwt jwt) {
		return new BookedResponse(this.myCare.book(sessionId(jwt), request.patientId(), request.doctorId(), request.startAt(),
				request.fullName(), request.reason(), idempotencyKey));
	}

	@Operation(summary = "Add a family member", description = "Somebody without a number of their own, such as a child "
			+ "or a parent, whom the hospital then reaches through mine. Needs my consent and my own registration "
			+ "(400 before my first appointment); 409 when the number reaches too many.")
	@PostMapping("/family")
	@ResponseStatus(HttpStatus.CREATED)
	FamilyMemberResponse addMyFamilyMember(@Valid @RequestBody AddMyFamilyMemberRequest request,
			@AuthenticationPrincipal Jwt jwt) {
		return FamilyMemberResponse.from(this.myCare.addFamilyMember(sessionId(jwt), request.fullName(),
				request.relationship(), request.dateOfBirth()));
	}

	@Operation(summary = "List today's medicine reminders", description = "Of me and my family, as the hospital's "
			+ "doctors and nurses entered them, with today's doses.")
	@GetMapping("/medicines")
	MyMedicinesResponse medicines(@AuthenticationPrincipal Jwt jwt) {
		return MyMedicinesResponse.from(this.myCare.medicines(sessionId(jwt)));
	}

	@Operation(summary = "Mark a dose as taken", description = "A dose of today or yesterday, at most an hour early "
			+ "(409 otherwise). Repeating it changes nothing.")
	@PostMapping("/medicines/{id}/taken")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void medicineTaken(@PathVariable UUID id, @Valid @RequestBody DoseTakenRequest request,
			@AuthenticationPrincipal Jwt jwt) {
		this.myCare.medicineTaken(sessionId(jwt), id, request.dueAt());
	}

	@Operation(summary = "Find blood", description = "Blood banks of the hospital's list, and volunteer donors of the "
			+ "group: first names of those who agreed to share their number, and how many more only the hospital "
			+ "calls.")
	@GetMapping("/blood")
	BloodSearchResponse bloodSearch(@RequestParam BloodGroup bloodGroup, @RequestParam(required = false) String district,
			@AuthenticationPrincipal Jwt jwt) {
		return BloodSearchResponse.from(this.myCare.bloodSearch(sessionId(jwt), bloodGroup, district));
	}

	@Operation(summary = "Get a donor's number", description = "Only of donors who agreed to share it. A few a day "
			+ "per number and per donor (429 after that); the same donor again within a day doesn't count.")
	@PostMapping("/blood/donors/{id}/contact")
	DonorContactResponse bloodDonorContact(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
		return new DonorContactResponse(this.myCare.bloodDonorContact(sessionId(jwt), id));
	}

	@Operation(summary = "Get my WhatsApp choice", description = "Offered is false when the hospital doesn't send "
			+ "on WhatsApp.")
	@GetMapping("/whatsapp")
	WhatsAppChoice myWhatsApp(@AuthenticationPrincipal Jwt jwt) {
		return this.myCare.whatsApp(sessionId(jwt));
	}

	@Operation(summary = "Get messages on WhatsApp, or stop", description = "With my consent, for my verified number. "
			+ "Messages that can't reach me on WhatsApp come by SMS.")
	@PutMapping("/whatsapp")
	WhatsAppChoice chooseWhatsApp(@Valid @RequestBody WhatsAppChoiceRequest request, @AuthenticationPrincipal Jwt jwt) {
		return this.myCare.chooseWhatsApp(sessionId(jwt), request.optIn());
	}

	@Operation(summary = "Get my donor registration", description = "Registered false when I am not a donor.")
	@GetMapping("/blood/donor")
	MyDonorResponse myDonorRegistration(@AuthenticationPrincipal Jwt jwt) {
		return this.myCare.myDonorRegistration(sessionId(jwt)).map(MyDonorResponse::from).orElse(MyDonorResponse.NONE);
	}

	@Operation(summary = "Register as a blood donor", description = "With my verified number, or change my details. "
			+ "Needs my consent; sharing my number with callers is a choice of its own.")
	@PutMapping("/blood/donor")
	MyDonorResponse registerAsDonor(@Valid @RequestBody RegisterDonorRequest request, @AuthenticationPrincipal Jwt jwt) {
		return MyDonorResponse.from(this.myCare.registerAsDonor(sessionId(jwt), request.fullName(), request.bloodGroup(),
				request.district(), request.sharePhone()));
	}

	@Operation(summary = "Stop being a blood donor", description = "Nobody is told about me any more.")
	@PostMapping("/blood/donor/withdraw")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void withdrawAsDonor(@AuthenticationPrincipal Jwt jwt) {
		this.myCare.withdrawAsDonor(sessionId(jwt));
	}

	@Operation(summary = "Move my appointment", description = "To another free time of the same doctor, before it starts.")
	@PostMapping("/appointments/{id}/reschedule")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void reschedule(@PathVariable UUID id, @Valid @RequestBody MoveMyAppointmentRequest request,
			@AuthenticationPrincipal Jwt jwt) {
		this.myCare.reschedule(sessionId(jwt), id, request.startAt());
	}

	@Operation(summary = "Cancel my appointment", description = "Before it starts.")
	@PostMapping("/appointments/{id}/cancel")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void cancel(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
		this.myCare.cancel(sessionId(jwt), id, null);
	}

	private static UUID sessionId(Jwt jwt) {
		return UUID.fromString(jwt.getClaimAsString(ServiceTokens.SESSION_ID));
	}

	record MyCareResponse(@Schema(description = "Null if nobody is registered with the number yet: the first booking "
			+ "then needs a name") @PersonalData String patientName,
			@Schema(description = "The confirmed number, masked: only the last four digits",
					example = "+••••••••3210") String phone,
			String timeZone,
			List<MyAppointmentResponse> upcoming, List<MyAppointmentResponse> past,
			@Schema(description = "Family members the number reaches") List<FamilyMemberResponse> family) {

		static MyCareResponse from(Overview overview) {
			return new MyCareResponse(overview.patientName(), overview.maskedPhone(), overview.zone().getId(),
					overview.upcoming().stream().map(MyAppointmentResponse::from).toList(),
					overview.past().stream().map(MyAppointmentResponse::from).toList(),
					overview.family().stream().map(FamilyMemberResponse::from).toList());
		}

		@Override
		public String toString() {
			return "MyCareResponse[***]";
		}

	}

	record MyAppointmentResponse(UUID id, UUID doctorId, String doctorName, Instant startAt, AppointmentStatus status,
			@Schema(description = "Only on the day of the appointment") MyTokenResponse token,
			@Schema(description = "Whom it is for: me or a family member") UUID patientId,
			@PersonalData String patientName) {

		static MyAppointmentResponse from(MyAppointment mine) {
			AppointmentInfo appointment = mine.appointment();
			return new MyAppointmentResponse(appointment.id(), appointment.doctorId(), mine.doctorName(),
					appointment.startAt(), appointment.status(), MyTokenResponse.from(mine.ticket()),
					appointment.patientId(), mine.patientName());
		}

		@Override
		public String toString() {
			return "MyAppointmentResponse[" + this.id + "]";
		}

	}

	record MyTokenResponse(int number, QueueStatus status,
			@Schema(description = "Patients who will be called before") int ahead) {

		static MyTokenResponse from(QueueTicket ticket) {
			return (ticket != null) ? new MyTokenResponse(ticket.number(), ticket.status(), ticket.ahead()) : null;
		}

	}

	record MyMessagesResponse(String timeZone, List<AppointmentMessagesResponse> appointments) {

		static MyMessagesResponse from(Correspondence correspondence) {
			return new MyMessagesResponse(correspondence.zone().getId(),
					correspondence.appointments().stream().map(AppointmentMessagesResponse::from).toList());
		}

	}

	record AppointmentMessagesResponse(UUID id, String doctorName, Instant startAt, AppointmentStatus status,
			List<MyMessageResponse> messages) {

		static AppointmentMessagesResponse from(AppointmentMessages about) {
			AppointmentInfo appointment = about.appointment();
			return new AppointmentMessagesResponse(appointment.id(), about.doctorName(), appointment.startAt(),
					appointment.status(), about.messages().stream().map(MyMessageResponse::from).toList());
		}

	}

	record MyMessageResponse(SentMessages.Kind kind, NotificationChannel channel, SentMessages.Outcome outcome,
			Instant at) {

		static MyMessageResponse from(SentMessage message) {
			return new MyMessageResponse(message.kind(), message.channel(), message.outcome(), message.at());
		}

	}

	record FreeTimeResponse(Instant startAt) {
	}

	record MyMedicinesResponse(String timeZone, List<MyMedicineResponse> reminders) {

		static MyMedicinesResponse from(MyMedicines medicines) {
			return new MyMedicinesResponse(medicines.zone().getId(), medicines.reminders()
				.stream()
				.map(reminder -> MyMedicineResponse.from(reminder, medicines.names().get(reminder.patientId())))
				.toList());
		}

	}

	record MyMedicineResponse(UUID id, UUID patientId, @PersonalData String patientName,
			@PersonalData String medicine,
			@Schema(description = "As the doctor or nurse gave them") @PersonalData String instructions,
			LocalDate endDate, List<MyDoseResponse> doses) {

		static MyMedicineResponse from(Reminder reminder, String patientName) {
			return new MyMedicineResponse(reminder.id(), reminder.patientId(), patientName, reminder.medicine(),
					reminder.instructions(), reminder.endDate(),
					reminder.doses().stream().map(dose -> new MyDoseResponse(dose.dueAt(), dose.takenAt())).toList());
		}

		@Override
		public String toString() {
			return "MyMedicineResponse[" + this.id + "]";
		}

	}

	record MyDoseResponse(Instant dueAt, @Schema(description = "Null while not marked as taken") Instant takenAt) {
	}

	record DoseTakenRequest(@NotNull Instant dueAt) {
	}

	record BloodSearchResponse(List<BloodBankResponse> banks, List<DonorChoiceResponse> donors,
			@Schema(description = "Donors of the group whom only the hospital calls") long otherDonors) {

		static BloodSearchResponse from(Search search) {
			return new BloodSearchResponse(search.banks()
				.stream()
				.map(bank -> new BloodBankResponse(bank.id(), bank.name(), bank.address(), bank.district(), bank.phone(),
						bank.openAllDay(), bank.latitude(), bank.longitude(), bank.source(), bank.verifiedOn()))
				.toList(),
					search.donors()
						.stream()
						.map(donor -> new DonorChoiceResponse(donor.id(), donor.firstName(), donor.district()))
						.toList(),
					search.otherDonors());
		}

	}

	record BloodBankResponse(UUID id, String name, String address, String district, String phone, boolean openAllDay,
			@Schema(description = "Degrees; null when the source doesn't say where the bank is") BigDecimal latitude,
			BigDecimal longitude, String source, LocalDate verifiedOn) {
	}

	record DonorChoiceResponse(UUID id, @PersonalData String firstName, String district) {

		@Override
		public String toString() {
			return "DonorChoiceResponse[" + this.id + "]";
		}

	}

	record DonorContactResponse(@PersonalData String phone) {

		@Override
		public String toString() {
			return "DonorContactResponse[***]";
		}

	}

	record RegisterDonorRequest(@PersonalData @NotBlank @Size(max = 100) String fullName, @NotNull BloodGroup bloodGroup,
			@NotBlank @Size(max = 100) String district,
			@Schema(description = "Callers with a verified number may get my number") boolean sharePhone,
			@Schema(description = "I agree to be asked for blood") @NotNull @AssertTrue Boolean consent) {

		@Override
		public String toString() {
			return "RegisterDonorRequest[***]";
		}

	}

	record MyDonorResponse(boolean registered, @PersonalData String fullName, BloodGroup bloodGroup, String district,
			boolean sharePhone) {

		static final MyDonorResponse NONE = new MyDonorResponse(false, null, null, null, false);

		static MyDonorResponse from(Donor donor) {
			return new MyDonorResponse(true, donor.fullName(), donor.bloodGroup(), donor.district(), donor.sharePhone());
		}

		@Override
		public String toString() {
			return "MyDonorResponse[" + this.registered + "]";
		}

	}

	record FamilyMemberResponse(UUID id, @PersonalData String fullName, Relationship relationship) {

		static FamilyMemberResponse from(PatientInfo member) {
			return new FamilyMemberResponse(member.id(), member.fullName(), member.relationship());
		}

		@Override
		public String toString() {
			return "FamilyMemberResponse[" + this.id + "]";
		}

	}

	record AddMyFamilyMemberRequest(@PersonalData @NotBlank @Size(max = 100) String fullName,
			@NotNull Relationship relationship, @PersonalData @PastOrPresent LocalDate dateOfBirth,
			@Schema(description = "I agree that the hospital reaches them through my number") @NotNull @AssertTrue Boolean consent) {

		@Override
		public String toString() {
			return "AddMyFamilyMemberRequest[" + this.relationship + "]";
		}

	}

	record BookMyAppointmentRequest(
			@Schema(description = "A family member; without it, the appointment is for me") UUID patientId,
			@NotNull UUID doctorId, @NotNull Instant startAt,
			@Schema(description = "Needed for the first appointment") @PersonalData @Size(
					max = 100) String fullName,
			@PersonalData @Size(max = 200) String reason) {

		@Override
		public String toString() {
			return "BookMyAppointmentRequest[doctor=" + this.doctorId + "]";
		}

	}

	record BookedResponse(UUID id) {
	}

	record MoveMyAppointmentRequest(@NotNull Instant startAt) {
	}

	record WhatsAppChoiceRequest(@Schema(description = "I agree to get the hospital's messages on WhatsApp") @NotNull Boolean optIn) {
	}

}
