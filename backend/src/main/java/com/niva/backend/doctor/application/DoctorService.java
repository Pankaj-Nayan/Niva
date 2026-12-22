package com.niva.backend.doctor.application;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.niva.backend.department.DepartmentDirectory;
import com.niva.backend.department.DepartmentInfo;
import com.niva.backend.doctor.domain.AvailabilityRule;
import com.niva.backend.doctor.domain.AvailabilityRuleRepository;
import com.niva.backend.doctor.domain.Doctor;
import com.niva.backend.doctor.domain.DoctorRepository;
import com.niva.backend.doctor.domain.ExceptionKind;
import com.niva.backend.doctor.domain.ScheduleException;
import com.niva.backend.doctor.domain.ScheduleExceptionRepository;
import com.niva.backend.identity.InviteAccepted;
import com.niva.backend.identity.StaffDirectory;
import com.niva.backend.shared.security.Role;
import com.niva.backend.shared.web.ConflictException;
import com.niva.backend.shared.web.InvalidRequestException;
import com.niva.backend.shared.web.ResourceNotFoundException;

import org.springframework.context.event.EventListener;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Doctor profiles and their working hours. */
@Service
public class DoctorService {

	static final int DEFAULT_CONSULTATION_MINUTES = 30;

	private final DoctorRepository doctors;

	private final AvailabilityRuleRepository rules;

	private final ScheduleExceptionRepository exceptions;

	private final DepartmentDirectory departments;

	private final StaffDirectory staff;

	private final Clock clock;

	DoctorService(DoctorRepository doctors, AvailabilityRuleRepository rules, ScheduleExceptionRepository exceptions,
			DepartmentDirectory departments, StaffDirectory staff, Clock clock) {
		this.doctors = doctors;
		this.rules = rules;
		this.exceptions = exceptions;
		this.departments = departments;
		this.staff = staff;
		this.clock = clock;
	}

	/**
	 * A doctor invited into a department gets a profile right away, with the department name as
	 * specialization until an admin edits it. It can't be booked before availability is set.
	 */
	@EventListener
	void createProfile(InviteAccepted event) {
		if (!Role.DOCTOR.name().equals(event.role()) || event.departmentId() == null) {
			return;
		}
		DepartmentInfo department = this.departments.find(event.departmentId()).orElseThrow();
		this.doctors.save(Doctor.create(department.id(), event.userId(), event.displayName(), department.name(),
				DEFAULT_CONSULTATION_MINUTES, this.clock.instant()));
	}

	@Transactional(readOnly = true)
	public List<Doctor> search(UUID departmentId, Boolean active) {
		return this.doctors.search(departmentId, active);
	}

	@Transactional(readOnly = true)
	public Doctor get(UUID id) {
		return this.doctors.findOneById(id).orElseThrow(() -> new ResourceNotFoundException("Doctor"));
	}

	@Transactional(readOnly = true)
	public Doctor getByUser(UUID userId) {
		return this.doctors.findByUserId(userId).orElseThrow(() -> new ResourceNotFoundException("Doctor profile"));
	}

	@Transactional
	public Doctor create(DoctorDetails details) {
		requireUsableDepartment(details.departmentId());
		requireDoctorAccount(details.userId());
		return save(Doctor.create(details.departmentId(), details.userId(), details.fullName(),
				details.specialization(), details.consultationMinutes(), this.clock.instant()));
	}

	@Transactional
	public Doctor update(UUID id, DoctorDetails details, boolean active) {
		Doctor doctor = get(id);
		if (!details.departmentId().equals(doctor.getDepartmentId())) {
			requireUsableDepartment(details.departmentId());
		}
		if (details.userId() != null && !details.userId().equals(doctor.getUserId())) {
			requireDoctorAccount(details.userId());
		}
		doctor.update(details.departmentId(), details.userId(), details.fullName(), details.specialization(),
				details.consultationMinutes(), active);
		return save(doctor);
	}

	@Transactional
	public void delete(UUID id) {
		this.doctors.delete(get(id));
		try {
			this.doctors.flush();
		}
		catch (DataIntegrityViolationException ex) {
			throw new ConflictException("The doctor has appointments. Deactivate the doctor instead.");
		}
	}

	@Transactional(readOnly = true)
	public List<AvailabilityRule> availability(UUID doctorId) {
		get(doctorId);
		return sorted(this.rules.findByDoctorId(doctorId));
	}

	/** Replaces the whole weekly schedule. */
	@Transactional
	public List<AvailabilityRule> replaceAvailability(UUID doctorId, List<WorkingHours> hours) {
		get(doctorId);
		List<AvailabilityRule> replacement = new ArrayList<>();
		for (WorkingHours entry : hours) {
			int start = minuteOf(entry.startTime());
			int end = minuteOf(entry.endTime());
			requireRange(start, end);
			replacement.add(AvailabilityRule.create(doctorId, entry.dayOfWeek(), start, end));
		}
		List<AvailabilityRule> ordered = sorted(replacement);
		for (int i = 1; i < ordered.size(); i++) {
			AvailabilityRule previous = ordered.get(i - 1);
			AvailabilityRule next = ordered.get(i);
			if (previous.getDayOfWeek() == next.getDayOfWeek() && next.getStartMinute() < previous.getEndMinute()) {
				throw new InvalidRequestException("Working hours overlap on " + next.getDayOfWeek());
			}
		}
		this.rules.deleteByDoctorId(doctorId);
		this.rules.saveAll(ordered);
		return ordered;
	}

	@Transactional(readOnly = true)
	public List<ScheduleException> exceptions(UUID doctorId, LocalDate from, LocalDate to) {
		get(doctorId);
		return this.exceptions.findOverlapping(doctorId, from, to);
	}

	/** @param startTime null together with {@code endTime} for whole days (time off only) */
	@Transactional
	public ScheduleException addException(UUID doctorId, ExceptionKind kind, LocalDate startDate, LocalDate endDate,
			LocalTime startTime, LocalTime endTime, String reason) {
		get(doctorId);
		if (endDate.isBefore(startDate)) {
			throw new InvalidRequestException("The end date must not be before the start date");
		}
		if ((startTime == null) != (endTime == null)) {
			throw new InvalidRequestException("Give both a start and an end time, or neither for whole days");
		}
		if (startTime == null && kind == ExceptionKind.EXTRA_HOURS) {
			throw new InvalidRequestException("Extra hours need a start and an end time");
		}
		int start = (startTime != null) ? minuteOf(startTime) : 0;
		int end = (endTime != null) ? minuteOf(endTime) : ScheduleException.MINUTES_PER_DAY;
		requireRange(start, end);
		return this.exceptions.save(ScheduleException.create(doctorId, kind, startDate, endDate, start, end, reason,
				this.clock.instant()));
	}

	@Transactional
	public void removeException(UUID doctorId, UUID exceptionId) {
		this.exceptions.delete(this.exceptions.findByIdAndDoctorId(exceptionId, doctorId)
			.orElseThrow(() -> new ResourceNotFoundException("Schedule exception")));
	}

	private void requireUsableDepartment(UUID departmentId) {
		if (this.departments.find(departmentId).filter(DepartmentInfo::active).isEmpty()) {
			throw new InvalidRequestException("The department does not exist or is inactive");
		}
	}

	private void requireDoctorAccount(UUID userId) {
		if (userId != null
				&& this.staff.find(userId).filter(member -> member.role() == Role.DOCTOR && member.active()).isEmpty()) {
			throw new InvalidRequestException("The user is not an active doctor account of this hospital");
		}
	}

	private Doctor save(Doctor doctor) {
		try {
			return this.doctors.saveAndFlush(doctor);
		}
		catch (DataIntegrityViolationException ex) {
			throw new ConflictException("The user account is already linked to another doctor");
		}
	}

	private static void requireRange(int start, int end) {
		if (end <= start) {
			throw new InvalidRequestException("The end time must be after the start time");
		}
	}

	private static int minuteOf(LocalTime time) {
		return time.getHour() * 60 + time.getMinute();
	}

	private static List<AvailabilityRule> sorted(List<AvailabilityRule> rules) {
		return rules.stream()
			.sorted(Comparator.comparing(AvailabilityRule::getDayOfWeek)
				.thenComparing(AvailabilityRule::getStartMinute))
			.toList();
	}

	public record DoctorDetails(UUID departmentId, UUID userId, String fullName, String specialization,
			int consultationMinutes) {
	}

	public record WorkingHours(DayOfWeek dayOfWeek, LocalTime startTime, LocalTime endTime) {
	}

}
