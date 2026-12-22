package com.niva.backend.doctor.application;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import com.niva.backend.doctor.Slot;
import com.niva.backend.doctor.domain.AvailabilityRule;
import com.niva.backend.doctor.domain.ExceptionKind;
import com.niva.backend.doctor.domain.ScheduleException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SlotCalculatorTests {

	private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

	private static final UUID DOCTOR = UUID.randomUUID();

	private static final LocalDate MONDAY = LocalDate.of(2027, 1, 4);

	@Test
	void splitsWorkingHoursAndDropsAnIncompleteLastSlot() {
		assertThat(times(MONDAY, MONDAY, 30, List.of(rule(DayOfWeek.MONDAY, "09:00", "10:45")), List.of()))
			.containsExactly("09:00", "09:30", "10:00");
	}

	@Test
	void usesTheHospitalTimeZone() {
		List<Slot> slots = SlotCalculator.slots(MONDAY, MONDAY, INDIA, 60,
				List.of(rule(DayOfWeek.MONDAY, "09:00", "10:00")), List.of());
		assertThat(slots).containsExactly(
				new Slot(Instant.parse("2027-01-04T03:30:00Z"), Instant.parse("2027-01-04T04:30:00Z")));
	}

	@Test
	void onlyMatchingWeekdaysProduceSlots() {
		assertThat(SlotCalculator.slots(MONDAY, MONDAY.plusDays(13), INDIA, 60,
				List.of(rule(DayOfWeek.TUESDAY, "09:00", "10:00")), List.of()))
			.hasSize(2);
	}

	@Test
	void timeOffRemovesTouchedSlotsWithoutShiftingOthers() {
		ScheduleException off = exception(ExceptionKind.TIME_OFF, "09:40", "10:00");
		assertThat(times(MONDAY, MONDAY, 30, List.of(rule(DayOfWeek.MONDAY, "09:00", "11:00")), List.of(off)))
			.containsExactly("09:00", "10:00", "10:30");
	}

	@Test
	void extraHoursMergeWithRegularHours() {
		ScheduleException extra = exception(ExceptionKind.EXTRA_HOURS, "09:30", "11:00");
		assertThat(times(MONDAY, MONDAY, 60, List.of(rule(DayOfWeek.MONDAY, "09:00", "10:00")), List.of(extra)))
			.containsExactly("09:00", "10:00");
	}

	@Test
	void localTimesSkippedByDaylightSavingAreNotOffered() {
		ZoneId berlin = ZoneId.of("Europe/Berlin");
		LocalDate springForward = LocalDate.of(2027, 3, 28); // 02:00 jumps to 03:00
		List<Slot> slots = SlotCalculator.slots(springForward, springForward, berlin, 60,
				List.of(rule(DayOfWeek.SUNDAY, "01:00", "04:00")), List.of());
		assertThat(slots).extracting(Slot::startAt)
			.containsExactly(Instant.parse("2027-03-28T00:00:00Z"), Instant.parse("2027-03-28T01:00:00Z"));
	}

	private static List<String> times(LocalDate from, LocalDate to, int minutes, List<AvailabilityRule> rules,
			List<ScheduleException> exceptions) {
		return SlotCalculator.slots(from, to, INDIA, minutes, rules, exceptions)
			.stream()
			.map(slot -> slot.startAt().atZone(INDIA).toLocalTime().toString())
			.toList();
	}

	private static AvailabilityRule rule(DayOfWeek day, String start, String end) {
		return AvailabilityRule.create(DOCTOR, day, minute(start), minute(end));
	}

	private static ScheduleException exception(ExceptionKind kind, String start, String end) {
		return ScheduleException.create(DOCTOR, kind, MONDAY, MONDAY, minute(start), minute(end), null, Instant.now());
	}

	private static int minute(String time) {
		return LocalTime.parse(time).toSecondOfDay() / 60;
	}

}
