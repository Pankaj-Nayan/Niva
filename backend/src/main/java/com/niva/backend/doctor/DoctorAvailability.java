package com.niva.backend.doctor;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.niva.backend.doctor.application.SlotCalculator;
import com.niva.backend.doctor.domain.AvailabilityRuleRepository;
import com.niva.backend.doctor.domain.Doctor;
import com.niva.backend.doctor.domain.DoctorRepository;
import com.niva.backend.doctor.domain.ScheduleExceptionRepository;
import com.niva.backend.hospital.HospitalDirectory;
import com.niva.backend.shared.web.InvalidRequestException;
import com.niva.backend.shared.web.ResourceNotFoundException;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Bookable times, derived from weekly rules, exceptions and existing bookings. */
@Service
@Transactional(readOnly = true)
public class DoctorAvailability {

	public static final int MAX_DAYS = 31;

	private final DoctorRepository doctors;

	private final AvailabilityRuleRepository rules;

	private final ScheduleExceptionRepository exceptions;

	private final HospitalDirectory hospitals;

	private final ObjectProvider<BookedTimes> bookedTimes;

	private final Clock clock;

	DoctorAvailability(DoctorRepository doctors, AvailabilityRuleRepository rules,
			ScheduleExceptionRepository exceptions, HospitalDirectory hospitals,
			ObjectProvider<BookedTimes> bookedTimes, Clock clock) {
		this.doctors = doctors;
		this.rules = rules;
		this.exceptions = exceptions;
		this.hospitals = hospitals;
		this.bookedTimes = bookedTimes;
		this.clock = clock;
	}

	/** Future slots that can still be booked. Dates are in the hospital's time zone, inclusive. */
	public List<Slot> freeSlots(UUID doctorId, LocalDate from, LocalDate to) {
		if (to.isBefore(from) || from.plusDays(MAX_DAYS).isBefore(to.plusDays(1))) {
			throw new InvalidRequestException("The date range must cover 1 to " + MAX_DAYS + " days");
		}
		List<Slot> scheduled = scheduledSlots(doctorId, from, to);
		if (scheduled.isEmpty()) {
			return scheduled;
		}
		Instant start = scheduled.getFirst().startAt();
		Instant end = scheduled.getLast().endAt();
		List<Slot> booked = this.bookedTimes.stream()
			.flatMap(source -> source.between(doctorId, start, end).stream())
			.toList();
		return scheduled.stream().filter(slot -> booked.stream().noneMatch(slot::overlaps)).toList();
	}

	/**
	 * The future slot of the doctor's schedule that starts exactly at the given time, whether or
	 * not it is booked.
	 */
	public Optional<Slot> scheduledSlotAt(UUID doctorId, Instant startAt) {
		LocalDate date = LocalDate.ofInstant(startAt, this.hospitals.current().timeZone());
		return scheduledSlots(doctorId, date, date).stream()
			.filter(slot -> slot.startAt().equals(startAt))
			.findFirst();
	}

	private List<Slot> scheduledSlots(UUID doctorId, LocalDate from, LocalDate to) {
		Doctor doctor = this.doctors.findOneById(doctorId)
			.orElseThrow(() -> new ResourceNotFoundException("Doctor"));
		if (!doctor.isActive()) {
			return List.of();
		}
		ZoneId zone = this.hospitals.current().timeZone();
		Instant now = this.clock.instant();
		return SlotCalculator
			.slots(from, to, zone, doctor.getConsultationMinutes(), this.rules.findByDoctorId(doctorId),
					this.exceptions.findOverlapping(doctorId, from, to))
			.stream()
			.filter(slot -> slot.startAt().isAfter(now))
			.toList();
	}

}
