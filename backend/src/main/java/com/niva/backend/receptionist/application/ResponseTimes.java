package com.niva.backend.receptionist.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Predicate;

import com.niva.backend.receptionist.domain.Callback;
import com.niva.backend.receptionist.domain.CallbackRepository;
import com.niva.backend.receptionist.domain.CallbackStatus;
import com.niva.backend.receptionist.domain.CareCase;
import com.niva.backend.receptionist.domain.CareCaseRepository;
import com.niva.backend.receptionist.domain.CareCaseState;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** How quickly staff answer what the assistant hands them: urgent cases and questions to call back about. */
@Service
public class ResponseTimes {

	private final CareCaseRepository cases;

	private final CallbackRepository callbacks;

	private final Clock clock;

	ResponseTimes(CareCaseRepository cases, CallbackRepository callbacks, Clock clock) {
		this.cases = cases;
		this.callbacks = callbacks;
		this.clock = clock;
	}

	/** Of what came in during the last {@code days} days. */
	@Transactional(readOnly = true)
	public Report report(int days) {
		Instant since = this.clock.instant().minus(Duration.ofDays(days));
		List<CareCase> cases = this.cases.findOpenedSince(since);
		List<Callback> callbacks = this.callbacks.findCreatedSince(since);
		return new Report(days,
				measure(cases, CareCase::getOpenedAt, CareCase::getAssignedAt,
						c -> c.getState() == CareCaseState.OPEN || c.getState() == CareCaseState.ESCALATED),
				measure(cases, CareCase::getOpenedAt, CareCase::getResolvedAt,
						c -> c.getState() != CareCaseState.RESOLVED),
				measure(callbacks, Callback::getCreatedAt, Callback::getClosedAt,
						c -> c.getStatus() == CallbackStatus.OPEN));
	}

	static <T> Measure measure(List<T> items, Function<T, Instant> from, Function<T, Instant> to,
			Predicate<T> waiting) {
		List<Duration> answered = items.stream()
			.filter(item -> to.apply(item) != null)
			.map(item -> Duration.between(from.apply(item), to.apply(item)))
			.sorted()
			.toList();
		return new Measure(answered.size(), percentile(answered, 0.5), percentile(answered, 0.9),
				(int) items.stream().filter(waiting).count());
	}

	/** Nearest rank: a time that was actually measured. Null without any. */
	static Duration percentile(List<Duration> sorted, double share) {
		if (sorted.isEmpty()) {
			return null;
		}
		int rank = (int) Math.ceil(share * sorted.size());
		return Objects.requireNonNull(sorted.get(Math.max(0, rank - 1)));
	}

	/** Counts and times only: nothing about a patient. */
	public record Report(int days, Measure careTaken, Measure careResolved, Measure callbacksClosed) {
	}

	/**
	 * @param answered how many got an answer
	 * @param waiting how many still wait for one
	 */
	public record Measure(int answered, Duration median, Duration slowestTenth, int waiting) {
	}

}
