package com.niva.backend.receptionist.web;

import java.time.Duration;

import com.niva.backend.receptionist.application.ResponseTimes;
import com.niva.backend.receptionist.application.ResponseTimes.Measure;
import com.niva.backend.receptionist.application.ResponseTimes.Report;
import com.niva.backend.shared.security.Access;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/receptionist/response-times")
@PreAuthorize(Access.FRONT_DESK)
@Tag(name = "AI receptionist")
class ResponseTimesController {

	private final ResponseTimes times;

	ResponseTimesController(ResponseTimes times) {
		this.times = times;
	}

	@Operation(summary = "How quickly staff answer what the assistant hands them",
			description = "Of the urgent care cases and questions to call back about that came in during the last "
					+ "days. Times in seconds; null when nothing was answered yet.")
	@GetMapping
	ResponseTimesResponse responseTimes(@RequestParam(defaultValue = "7") @Min(1) @Max(30) int days) {
		return ResponseTimesResponse.from(this.times.report(days));
	}

	record ResponseTimesResponse(int days,
			@Schema(description = "From opening a care case until somebody took it") MeasureResponse careTaken,
			@Schema(description = "From opening a care case until it was resolved") MeasureResponse careResolved,
			@Schema(description = "From a question until somebody marked it as called back; closed questions "
					+ "are deleted after a while") MeasureResponse callbacksClosed) {

		static ResponseTimesResponse from(Report report) {
			return new ResponseTimesResponse(report.days(), MeasureResponse.from(report.careTaken()),
					MeasureResponse.from(report.careResolved()), MeasureResponse.from(report.callbacksClosed()));
		}

	}

	record MeasureResponse(int answered, Long medianSeconds,
			@Schema(description = "Nine in ten were answered within this") Long slowestTenthSeconds,
			@Schema(description = "Still waiting for an answer") int waiting) {

		static MeasureResponse from(Measure measure) {
			return new MeasureResponse(measure.answered(), seconds(measure.median()),
					seconds(measure.slowestTenth()), measure.waiting());
		}

		private static Long seconds(Duration duration) {
			return (duration != null) ? duration.toSeconds() : null;
		}

	}

}
