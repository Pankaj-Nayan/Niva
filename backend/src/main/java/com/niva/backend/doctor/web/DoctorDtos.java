package com.niva.backend.doctor.web;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import com.niva.backend.doctor.Slot;
import com.niva.backend.doctor.application.DoctorService.DoctorDetails;
import com.niva.backend.doctor.application.DoctorService.WorkingHours;
import com.niva.backend.doctor.domain.AvailabilityRule;
import com.niva.backend.doctor.domain.Doctor;
import com.niva.backend.doctor.domain.ExceptionKind;
import com.niva.backend.doctor.domain.ScheduleException;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

final class DoctorDtos {

	private DoctorDtos() {
	}

	record CreateDoctorRequest(@NotNull UUID departmentId,
			@Schema(description = "Active DOCTOR account to link; optional") UUID userId,
			@NotBlank @Size(max = 100) String fullName, @NotBlank @Size(max = 100) String specialization,
			@NotNull @Min(5) @Max(240) Integer consultationMinutes) {

		DoctorDetails details() {
			return new DoctorDetails(this.departmentId, this.userId, this.fullName, this.specialization,
					this.consultationMinutes);
		}

	}

	record UpdateDoctorRequest(@NotNull UUID departmentId, UUID userId, @NotBlank @Size(max = 100) String fullName,
			@NotBlank @Size(max = 100) String specialization, @NotNull @Min(5) @Max(240) Integer consultationMinutes,
			@NotNull Boolean active) {

		DoctorDetails details() {
			return new DoctorDetails(this.departmentId, this.userId, this.fullName, this.specialization,
					this.consultationMinutes);
		}

	}

	record DoctorResponse(UUID id, UUID departmentId, UUID userId, String fullName, String specialization,
			int consultationMinutes, boolean active) {

		static DoctorResponse from(Doctor doctor) {
			return new DoctorResponse(doctor.getId(), doctor.getDepartmentId(), doctor.getUserId(),
					doctor.getFullName(), doctor.getSpecialization(), doctor.getConsultationMinutes(),
					doctor.isActive());
		}

	}

	record WorkingHoursDto(@NotNull DayOfWeek dayOfWeek,
			@Schema(type = "string", example = "09:00") @NotNull LocalTime startTime,
			@Schema(type = "string", example = "13:00") @NotNull LocalTime endTime) {

		WorkingHours toWorkingHours() {
			return new WorkingHours(this.dayOfWeek, this.startTime, this.endTime);
		}

		static WorkingHoursDto from(AvailabilityRule rule) {
			return new WorkingHoursDto(rule.getDayOfWeek(), timeOf(rule.getStartMinute()), timeOf(rule.getEndMinute()));
		}

	}

	record ReplaceAvailabilityRequest(@NotNull @Size(max = 50) List<@Valid @NotNull WorkingHoursDto> workingHours) {
	}

	record CreateExceptionRequest(@NotNull ExceptionKind kind, @NotNull LocalDate startDate,
			@NotNull LocalDate endDate,
			@Schema(type = "string", example = "09:00", description = "Omit both times for whole days off") LocalTime startTime,
			@Schema(type = "string", example = "13:00") LocalTime endTime, @Size(max = 200) String reason) {
	}

	record ExceptionResponse(UUID id, ExceptionKind kind, LocalDate startDate, LocalDate endDate, boolean allDay,
			@Schema(type = "string") LocalTime startTime, @Schema(type = "string") LocalTime endTime, String reason) {

		static ExceptionResponse from(ScheduleException exception) {
			boolean allDay = exception.isAllDay();
			return new ExceptionResponse(exception.getId(), exception.getKind(), exception.getStartDate(),
					exception.getEndDate(), allDay, allDay ? null : timeOf(exception.getStartMinute()),
					allDay ? null : timeOf(exception.getEndMinute()), exception.getReason());
		}

	}

	record SlotResponse(Instant startAt, Instant endAt) {

		static SlotResponse from(Slot slot) {
			return new SlotResponse(slot.startAt(), slot.endAt());
		}

	}

	private static LocalTime timeOf(int minute) {
		return LocalTime.of(minute / 60, minute % 60);
	}

}
