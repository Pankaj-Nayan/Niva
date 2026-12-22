package com.niva.backend.receptionist.web;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.UUID;

import com.niva.backend.appointment.AppointmentInfo;
import com.niva.backend.appointment.AppointmentStatus;
import com.niva.backend.department.DepartmentInfo;
import com.niva.backend.doctor.DoctorInfo;
import com.niva.backend.doctor.Slot;
import com.niva.backend.hospital.HospitalInfo;
import com.niva.backend.knowledge.HospitalInformation.InformationText;
import com.niva.backend.patient.PatientDirectory.FindOrCreateResult;
import com.niva.backend.receptionist.domain.Callback;
import com.niva.backend.shared.privacy.PersonalData;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

final class AiToolDtos {

	private AiToolDtos() {
	}

	record HospitalTool(String name, String timeZone, LocalDate today) {

		static HospitalTool from(HospitalInfo hospital, Instant now) {
			return new HospitalTool(hospital.name(), hospital.timeZone().getId(),
					LocalDate.ofInstant(now, hospital.timeZone()));
		}

	}

	record InformationTitleTool(UUID id, String title, String topic) {

		static InformationTitleTool from(InformationText text) {
			return new InformationTitleTool(text.id(), text.title(), text.topic());
		}

	}

	record InformationTool(UUID id, String title, String content) {

		static InformationTool from(InformationText text) {
			return new InformationTool(text.id(), text.title(), text.content());
		}

	}

	record CallbackToolRequest(@PersonalData @NotBlank @Size(max = Callback.MAX_QUESTION_LENGTH) String question) {

		@Override
		public String toString() {
			return "CallbackToolRequest[***]";
		}

	}

	record CallbackTool(UUID id) {
	}

	record DepartmentTool(UUID id, String name, String description) {

		static DepartmentTool from(DepartmentInfo department) {
			return new DepartmentTool(department.id(), department.name(), department.description());
		}

	}

	record DoctorTool(UUID id, UUID departmentId, String name, String specialization) {

		static DoctorTool from(DoctorInfo doctor) {
			return new DoctorTool(doctor.id(), doctor.departmentId(), doctor.fullName(), doctor.specialization());
		}

	}

	record SlotTool(@Schema(description = "Pass this value when booking") Instant startAt,
			@Schema(description = "The same time in the hospital's time zone") LocalDateTime localStart) {

		static SlotTool from(Slot slot, ZoneId zone) {
			return new SlotTool(slot.startAt(), LocalDateTime.ofInstant(slot.startAt(), zone));
		}

	}

	record FindOrCreatePatientRequest(@PersonalData @NotBlank @Size(max = 100) String fullName,
			@PersonalData @NotBlank @Size(max = 30) String phone) {

		@Override
		public String toString() {
			return "FindOrCreatePatientRequest[***]";
		}

	}

	record PatientTool(UUID id, @Schema(description = "false if the phone number was already registered") boolean created) {

		static PatientTool from(FindOrCreateResult result) {
			return new PatientTool(result.patient().id(), result.created());
		}

	}

	record FindAppointmentsRequest(@PersonalData @NotBlank @Size(max = 30) String phone) {

		@Override
		public String toString() {
			return "FindAppointmentsRequest[***]";
		}

	}

	record BookToolRequest(@NotNull UUID patientId, @NotNull UUID doctorId, @NotNull Instant startAt,
			@PersonalData @Size(max = 200) String reason) {

		@Override
		public String toString() {
			return "BookToolRequest[doctor=" + this.doctorId + "]";
		}

	}

	record RescheduleToolRequest(@PersonalData @NotBlank @Size(max = 30) String phone, @NotNull Instant startAt) {

		@Override
		public String toString() {
			return "RescheduleToolRequest[***]";
		}

	}

	record CancelToolRequest(@PersonalData @NotBlank @Size(max = 30) String phone,
			@PersonalData @Size(max = 200) String reason) {

		@Override
		public String toString() {
			return "CancelToolRequest[***]";
		}

	}

	record AppointmentTool(UUID id, UUID doctorId, String doctorName, Instant startAt, LocalDateTime localStart,
			AppointmentStatus status) {

		static AppointmentTool from(AppointmentInfo appointment, DoctorInfo doctor, ZoneId zone) {
			return new AppointmentTool(appointment.id(), appointment.doctorId(), doctor.fullName(),
					appointment.startAt(), LocalDateTime.ofInstant(appointment.startAt(), zone), appointment.status());
		}

	}

}
