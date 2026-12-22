package com.niva.backend.doctor.application;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import com.niva.backend.doctor.Slot;
import com.niva.backend.doctor.domain.AvailabilityRule;
import com.niva.backend.doctor.domain.ExceptionKind;
import com.niva.backend.doctor.domain.ScheduleException;

/**
 * Turns working hours into slots. Slots sit on a grid that starts with each working period, so
 * time off removes the slots it touches and never shifts the others.
 */
public final class SlotCalculator {

	private SlotCalculator() {
	}

	public static List<Slot> slots(LocalDate from, LocalDate to, ZoneId zone, int slotMinutes,
			List<AvailabilityRule> rules, List<ScheduleException> exceptions) {
		List<Slot> slots = new ArrayList<>();
		for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
			for (Period period : workingPeriods(date, rules, exceptions)) {
				for (int start = period.start(); start + slotMinutes <= period.end(); start += slotMinutes) {
					Period slot = new Period(start, start + slotMinutes);
					if (!isTimeOff(date, slot, exceptions)) {
						addIfOnClock(slots, date, start, slotMinutes, zone);
					}
				}
			}
		}
		return slots;
	}

	/** Weekly rules plus extra hours, with overlapping and adjacent periods merged. */
	private static List<Period> workingPeriods(LocalDate date, List<AvailabilityRule> rules,
			List<ScheduleException> exceptions) {
		Stream<Period> weekly = rules.stream()
			.filter(rule -> rule.getDayOfWeek() == date.getDayOfWeek())
			.map(rule -> new Period(rule.getStartMinute(), rule.getEndMinute()));
		Stream<Period> extra = exceptions.stream()
			.filter(exception -> exception.getKind() == ExceptionKind.EXTRA_HOURS && exception.covers(date))
			.map(exception -> new Period(exception.getStartMinute(), exception.getEndMinute()));
		List<Period> merged = new ArrayList<>();
		for (Period period : Stream.concat(weekly, extra).sorted(Comparator.comparingInt(Period::start)).toList()) {
			if (!merged.isEmpty() && period.start() <= merged.getLast().end()) {
				Period last = merged.removeLast();
				merged.add(new Period(last.start(), Math.max(last.end(), period.end())));
			}
			else {
				merged.add(period);
			}
		}
		return merged;
	}

	private static boolean isTimeOff(LocalDate date, Period slot, List<ScheduleException> exceptions) {
		return exceptions.stream()
			.filter(exception -> exception.getKind() == ExceptionKind.TIME_OFF && exception.covers(date))
			.anyMatch(exception -> exception.getStartMinute() < slot.end() && slot.start() < exception.getEndMinute());
	}

	/** Skips local times that don't exist because clocks move forward that day. */
	private static void addIfOnClock(List<Slot> slots, LocalDate date, int startMinute, int slotMinutes, ZoneId zone) {
		LocalTime time = LocalTime.of(startMinute / 60, startMinute % 60);
		ZonedDateTime start = ZonedDateTime.of(date, time, zone);
		if (start.toLocalTime().equals(time)) {
			Instant startAt = start.toInstant();
			slots.add(new Slot(startAt, startAt.plus(Duration.ofMinutes(slotMinutes))));
		}
	}

	private record Period(int start, int end) {
	}

}
