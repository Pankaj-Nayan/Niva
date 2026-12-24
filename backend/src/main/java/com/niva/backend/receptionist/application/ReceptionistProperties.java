package com.niva.backend.receptionist.application;

import java.net.URI;
import java.time.Duration;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param serviceTokenTtl lifetime of tokens for and from AI services; one conversation turn must
 *     fit into it
 * @param toolCallsPerMinute limit per hospital
 * @param aiUrl base URL of the AI receptionist service
 * @param aiTimeout longest wait for an answer; the service itself gives up after 90 seconds
 * @param messagesPerMinute chat messages allowed per user
 * @param sessionIdle a conversation can't be continued after this long without a message; keep it
 *     below the AI service's session TTL
 */
@ConfigurationProperties("niva.receptionist")
public record ReceptionistProperties(
		@DefaultValue("3m") Duration serviceTokenTtl,
		@DefaultValue("120") int toolCallsPerMinute,
		@DefaultValue("http://localhost:8000") URI aiUrl,
		@DefaultValue("100s") Duration aiTimeout,
		@DefaultValue("20") int messagesPerMinute,
		@DefaultValue("30m") Duration sessionIdle,
		@DefaultValue PatientChat patientChat,
		@DefaultValue Care care,
		@DefaultValue Messengers messengers,
		@DefaultValue Voice voice) {

	/**
	 * Voice calls from the patient's browser, through LiveKit. Off while {@code livekitUrl} is empty.
	 * @param livekitUrl where browsers reach LiveKit (wss:// in production)
	 * @param livekitInternalUrl where the voice agent reaches it; the same if empty
	 * @param apiKey of LiveKit, which trusts tokens signed with the secret
	 * @param apiSecret at least 32 characters
	 * @param agentUrl of the voice agent
	 * @param maxCall a call ends after so long
	 * @param callsPerHour per conversation
	 */
	public record Voice(@DefaultValue("") String livekitUrl, @DefaultValue("") String livekitInternalUrl,
			@DefaultValue("") String apiKey, @DefaultValue("") String apiSecret,
			@DefaultValue("http://localhost:8100") URI agentUrl, @DefaultValue("15m") Duration maxCall,
			@DefaultValue("6") int callsPerHour) {

		public boolean enabled() {
			return !this.livekitUrl.isBlank() && !this.apiKey.isBlank() && !this.apiSecret.isBlank();
		}

		public String agentLivekitUrl() {
			return this.livekitInternalUrl.isBlank() ? this.livekitUrl : this.livekitInternalUrl;
		}

		@Override
		public String toString() {
			return "Voice[livekitUrl=" + this.livekitUrl + ", agentUrl=" + this.agentUrl + "]";
		}

	}

	/** @param chatRetention a WhatsApp number or Telegram chat is forgotten after so long without a message */
	public record Messengers(@DefaultValue("180d") Duration chatRetention) {
	}

	/**
	 * @param highResponse a HIGH case nobody has taken is escalated after this long
	 * @param mediumResponse the same for MEDIUM
	 */
	public record Care(@DefaultValue("2m") Duration highResponse, @DefaultValue("15m") Duration mediumResponse) {

		public Duration responseTime(com.niva.backend.receptionist.domain.Urgency urgency) {
			return (urgency == com.niva.backend.receptionist.domain.Urgency.HIGH) ? this.highResponse
					: this.mediumResponse;
		}

	}

	/**
	 * Limits of the public chat. They bound what strangers can cost a hospital in SMS and model use.
	 * @param smsPrefixes numbers must start with one of these to get a code: fraudsters earn from
	 *     messages to expensive destinations
	 * @param codeTtl how long a code is valid
	 * @param maxAttempts wrong codes before a new one is needed
	 * @param tokenTtl the longest possible conversation
	 * @param codeCooldown between two codes for a number
	 * @param codesPerHospitalAndDay bounds what the messages of one hospital can cost
	 * @param rememberFor how long a patient stays signed in on a device after the last visit
	 * @param secureCookie false only for development without HTTPS
	 * @param appUrl address of the web app; phones offer a code only on this site
	 * @param codesPerPhoneAndDay across all hospitals, so that nobody can be flooded with messages
	 * @param publicRequestsPerIpAndMinute without a token: looking up a hospital, trying codes
	 * @param messagesPerPhoneAndHour across a number's conversations, so that one person can't use up
	 *     the limit of the hospital
	 * @param requestsPerMinute per conversation, for the patient's appointments
	 * @param changesPerHour per phone number, appointments a patient can book, move or cancel without the assistant
	 */
	public record PatientChat(
			@DefaultValue("+91") List<String> smsPrefixes,
			@DefaultValue("5m") Duration codeTtl,
			@DefaultValue("5") int maxAttempts,
			@DefaultValue("3") int codesPerPhone,
			@DefaultValue("10") int codesPerPhoneAndDay,
			@DefaultValue("10") int codesPerIp,
			@DefaultValue("15m") Duration codeWindow,
			@DefaultValue("100") int codesPerHospitalAndHour,
			@DefaultValue("500") int codesPerHospitalAndDay,
			@DefaultValue("60s") Duration codeCooldown,
			@DefaultValue("30d") Duration rememberFor,
			@DefaultValue("true") boolean secureCookie,
			@DefaultValue("http://localhost:3000") URI appUrl,
			@DefaultValue("120") int publicRequestsPerIpAndMinute,
			@DefaultValue("60m") Duration tokenTtl,
			@DefaultValue("10") int messagesPerMinute,
			@DefaultValue("100") int messagesPerPhoneAndHour,
			@DefaultValue("1000") int messagesPerHospitalAndHour,
			@DefaultValue("60") int requestsPerMinute,
			@DefaultValue("20") int changesPerHour) {
	}
}
