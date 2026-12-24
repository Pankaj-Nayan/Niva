package com.niva.backend.receptionist.application;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ResponseTimesTests {

	private static final Instant START = Instant.parse("2026-12-24T08:00:00Z");

	/** Minutes until an answer, or null without one. */
	private record Item(Integer minutes) {
	}

	private static ResponseTimes.Measure measure(Integer... minutes) {
		return ResponseTimes.measure(Arrays.stream(minutes).map(Item::new).toList(), item -> START,
				item -> (item.minutes() != null) ? START.plus(Duration.ofMinutes(item.minutes())) : null,
				item -> item.minutes() == null);
	}

	@Test
	void medianAndSlowestTenthAreTimesThatWereMeasured() {
		Integer[] minutes = IntStream.rangeClosed(1, 10).boxed().toArray(Integer[]::new);
		ResponseTimes.Measure measure = measure(minutes);
		assertThat(measure.answered()).isEqualTo(10);
		assertThat(measure.median()).isEqualTo(Duration.ofMinutes(5));
		assertThat(measure.slowestTenth()).isEqualTo(Duration.ofMinutes(9));
		assertThat(measure.waiting()).isZero();
	}

	@Test
	void unansweredOnesWaitAndCountNoTime() {
		ResponseTimes.Measure measure = measure(30, null, null);
		assertThat(measure.answered()).isEqualTo(1);
		assertThat(measure.median()).isEqualTo(Duration.ofMinutes(30));
		assertThat(measure.slowestTenth()).isEqualTo(Duration.ofMinutes(30));
		assertThat(measure.waiting()).isEqualTo(2);
	}

	@Test
	void nothingAnsweredHasNoTimes() {
		ResponseTimes.Measure measure = measure();
		assertThat(measure.median()).isNull();
		assertThat(measure.slowestTenth()).isNull();
	}

}
