package com.niva.backend.receptionist.application;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.niva.backend.patient.PatientDataSource;
import com.niva.backend.patient.PatientInfo;
import com.niva.backend.receptionist.domain.CallbackRepository;
import com.niva.backend.receptionist.domain.Consent;
import com.niva.backend.receptionist.domain.ConsentRepository;
import com.niva.backend.receptionist.domain.CareCase;
import com.niva.backend.receptionist.domain.CareCaseRepository;
import com.niva.backend.receptionist.domain.CareOutcome;
import com.niva.backend.receptionist.domain.Urgency;
import com.niva.backend.receptionist.domain.MessageAuthor;
import com.niva.backend.receptionist.domain.ReceptionistMessageRepository;
import com.niva.backend.receptionist.domain.ReceptionistSession;
import com.niva.backend.receptionist.domain.ReceptionistSessionRepository;
import com.niva.backend.shared.i18n.Language;
import com.niva.backend.shared.privacy.PersonalData;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Conversations of the patient's verified phone number. Those that staff ran aren't linked to a
 * patient; they disappear with the retention period of transcripts.
 */
@Component
@Order(3)
class PatientConversationData implements PatientDataSource {

	private final ReceptionistSessionRepository sessions;

	private final ReceptionistMessageRepository messages;

	private final CallbackRepository callbacks;

	private final ConsentRepository consents;

	private final CareCaseRepository cases;

	private final Clock clock;

	PatientConversationData(ReceptionistSessionRepository sessions, ReceptionistMessageRepository messages,
			CallbackRepository callbacks, ConsentRepository consents, CareCaseRepository cases, Clock clock) {
		this.sessions = sessions;
		this.messages = messages;
		this.callbacks = callbacks;
		this.consents = consents;
		this.cases = cases;
		this.clock = clock;
	}

	@Override
	public String name() {
		return "conversations";
	}

	@Override
	public List<ExportedConversation> export(PatientInfo patient) {
		if (patient.phone() == null) {
			return List.of(); // a family member: the conversations are their guardian's
		}
		return this.sessions.findByVerifiedPhoneOrderByStartedAt(patient.phone()).stream().map(this::export).toList();
	}

	private ExportedConversation export(ReceptionistSession session) {
		return new ExportedConversation(session.getStartedAt(), session.getLanguage(),
				this.consents.findBySessionId(session.getId()).map(Consent::getAgreedAt).orElse(null),
				session.getHandoffReason(),
				this.messages.findBySessionIdOrderByPosition(session.getId())
					.stream()
					.map(message -> new ExportedMessage(message.getCreatedAt(), message.getAuthor(), message.getContent()))
					.toList(),
				this.callbacks.findBySessionIdOrderByCreatedAt(session.getId())
					.stream()
					.map(callback -> callback.getQuestion())
					.toList(),
				this.cases.findBySessionIdInOrderByOpenedAt(List.of(session.getId()))
					.stream()
					.map(careCase -> new ExportedCase(careCase.getOpenedAt(), careCase.getUrgency(),
							careCase.getOutcome(), careCase.getOutcomeNote()))
					.toList());
	}

	@Override
	public void erase(PatientInfo patient) {
		if (patient.phone() == null) {
			return;
		}
		List<ReceptionistSession> found = this.sessions.findByVerifiedPhoneOrderByStartedAt(patient.phone());
		if (found.isEmpty()) {
			return;
		}
		List<UUID> ids = found.stream().map(ReceptionistSession::getId).toList();
		this.messages.deleteOf(ids);
		this.callbacks.deleteOf(ids);
		found.forEach(session -> session.forgetCaller(this.clock.instant()));
		this.cases.findBySessionIdInOrderByOpenedAt(ids).forEach(CareCase::forgetNote);
	}

	record ExportedCase(Instant openedAt, Urgency urgency, CareOutcome outcome, @PersonalData String outcomeNote) {

		@Override
		public String toString() {
			return "ExportedCase[***]";
		}

	}

	record ExportedConversation(Instant startedAt, Language language, Instant agreedToAiAt,
			@PersonalData String handoffReason,
			List<ExportedMessage> messages, @PersonalData List<String> questionsForStaff, List<ExportedCase> careCases) {

		@Override
		public String toString() {
			return "ExportedConversation[***]";
		}

	}

	record ExportedMessage(Instant at, MessageAuthor author, @PersonalData String text) {

		@Override
		public String toString() {
			return "ExportedMessage[***]";
		}

	}

}
