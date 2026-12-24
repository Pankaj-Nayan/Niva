package com.niva.backend.notification.web;

import java.util.Map;
import java.util.UUID;

import com.niva.backend.notification.TwilioWebhooks;
import com.niva.backend.notification.application.DeliveryReports;
import io.swagger.v3.oas.annotations.Hidden;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Twilio reports here whether a WhatsApp message arrived. */
@RestController
@Hidden // for Twilio and Telegram, not API clients; see docs/deployment.md
class TwilioReportController {

	private static final Logger log = LoggerFactory.getLogger(TwilioReportController.class);

	private final TwilioWebhooks twilio;

	private final DeliveryReports reports;

	TwilioReportController(TwilioWebhooks twilio, DeliveryReports reports) {
		this.twilio = twilio;
		this.reports = reports;
	}

	/** Signed by Twilio, 403 otherwise. An undelivered WhatsApp message goes by SMS. */
	@PostMapping(path = "/api/v1/webhooks/twilio/status/{id}", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void twilioReport(@PathVariable UUID id, @RequestParam Map<String, String> form,
			@RequestHeader(name = "X-Twilio-Signature", required = false) String signature) {
		if (!this.twilio.isSigned("/api/v1/webhooks/twilio/status/" + id, form, signature)) {
			log.warn("A delivery report without a valid Twilio signature was refused");
			throw new ResponseStatusException(HttpStatus.FORBIDDEN);
		}
		this.reports.report(id, form.getOrDefault("MessageStatus", ""), form.get("ErrorCode"));
	}

}
