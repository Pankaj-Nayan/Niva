package com.niva.backend.receptionist.web;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.niva.backend.notification.Messenger;
import com.niva.backend.notification.MessagingChannels;
import com.niva.backend.notification.SimulatedReplies;
import com.niva.backend.receptionist.application.MessengerConversations;
import com.niva.backend.receptionist.application.MessengerConversations.Incoming;
import com.niva.backend.receptionist.domain.InboxMessage;
import com.niva.backend.receptionist.domain.SessionMedium;
import com.niva.backend.shared.security.Access;
import com.niva.backend.shared.web.ConflictException;
import com.niva.backend.shared.web.InvalidRequestException;
import com.niva.backend.shared.web.ResourceNotFoundException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Development only: a hospital admin writes as a patient on WhatsApp or Telegram, without a Twilio account or a bot.
 * Messages take the same way as real ones from the inbox on; replies are kept in memory. 404 when it is off, always in
 * production.
 */
@RestController
@RequestMapping("/api/v1/messaging/simulator")
@Tag(name = "Messaging")
class MessengerSimulatorController {

	private final SimulatedReplies replies;

	private final MessagingChannels channels;

	private final MessengerConversations conversations;

	MessengerSimulatorController(SimulatedReplies replies, MessagingChannels channels,
			MessengerConversations conversations) {
		this.replies = replies;
		this.channels = channels;
		this.conversations = conversations;
	}

	@Operation(summary = "Write as a patient (simulator)", description = "Development only, 404 otherwise. 409 if the "
			+ "hospital hasn't switched the messenger on. The assistant answers within seconds; read the replies with "
			+ "the next call.")
	@PostMapping("/messages")
	@PreAuthorize(Access.HOSPITAL_ADMIN)
	@ResponseStatus(HttpStatus.ACCEPTED)
	void simulateMessage(@Valid @RequestBody SimulatedMessageRequest request) {
		requireOn(request.messenger());
		String address = address(request.messenger(), request.from());
		boolean sharesContact = request.sharedPhone() != null;
		if (sharesContact && request.messenger() != Messenger.TELEGRAM) {
			throw new InvalidRequestException("Only Telegram users share their number in the chat");
		}
		InboxMessage.Kind kind = sharesContact ? InboxMessage.Kind.CONTACT : InboxMessage.Kind.TEXT;
		String content = sharesContact ? request.sharedPhone() : (request.text() == null) ? "" : request.text();
		this.conversations.receive(new Incoming(SessionMedium.valueOf(request.messenger().name()), address,
				"sim-" + UUID.randomUUID(), kind, content, null));
	}

	@Operation(summary = "Read the replies to a simulated patient", description = "Development only, 404 otherwise. "
			+ "Oldest first, the latest 50, kept in memory until the backend restarts.")
	@GetMapping("/replies")
	@PreAuthorize(Access.HOSPITAL_ADMIN)
	List<SimulatedReplyResponse> simulatedReplies(@RequestParam Messenger messenger, @RequestParam String from) {
		requireOn(messenger);
		return this.replies.to(messenger, address(messenger, from))
			.stream()
			.map(reply -> new SimulatedReplyResponse(reply.text(), reply.asksForContact(), reply.at()))
			.toList();
	}

	private void requireOn(Messenger messenger) {
		if (!this.replies.isOn()) {
			throw new ResourceNotFoundException("Simulator");
		}
		if (!this.channels.isOpen(messenger)) {
			throw new ConflictException("Set up and switch on " + messenger + " in the settings first");
		}
	}

	private static String address(Messenger messenger, String from) {
		String pattern = (messenger == Messenger.WHATSAPP) ? "\\+[1-9]\\d{7,14}" : "[1-9]\\d{0,14}";
		if (from == null || !from.matches(pattern)) {
			throw new InvalidRequestException((messenger == Messenger.WHATSAPP)
					? "Write the number as +91 and 10 digits, without spaces" : "A chat id is digits only");
		}
		return from;
	}

	record SimulatedMessageRequest(
			@Schema(description = "WhatsApp: the patient's number, E.164; Telegram: a chat id") @NotNull @Size(
					max = 20) String from,
			@NotNull Messenger messenger,
			@Schema(description = "What the patient writes") @Size(max = 2000) String text,
			@Schema(description = "Telegram only: the patient taps the button and shares this number") @Pattern(
					regexp = "\\+?[1-9]\\d{7,14}") String sharedPhone) {

		@Override
		public String toString() {
			return "SimulatedMessageRequest[" + this.messenger + "]";
		}

	}

	record SimulatedReplyResponse(String text,
			@Schema(description = "Telegram: the reply shows the button that shares the number") boolean asksForContact,
			Instant at) {

		@Override
		public String toString() {
			return "SimulatedReplyResponse[***]";
		}

	}

}
