package com.niva.backend.receptionist.application;

import com.niva.backend.receptionist.application.AiReceptionistClient.AiReply;
import com.niva.backend.receptionist.domain.Urgency;
import com.niva.backend.shared.i18n.Language;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

class AssistantDownTests {

	@ParameterizedTest
	@EnumSource(Language.class)
	void handsOverInTheCallersLanguageAndNamesTheEmergencyNumber(Language language) {
		AiReply reply = AssistantDown.reply(language);
		assertThat(reply.handoff()).isTrue();
		assertThat(reply.handoffReason()).isEqualTo(AssistantDown.HANDOFF_REASON);
		assertThat(reply.reply()).isEqualTo(AssistantDown.text(language)).contains("112");
		assertThat(reply.action()).as("nothing was changed").isNull();
		assertThat(reply.awaitingConfirmation()).isFalse();
		assertThat(Urgency.parse(reply.urgency())).as("urgency is left as it was").isEqualTo(Urgency.NONE);
	}

	@ParameterizedTest
	@EnumSource(value = Language.class, names = { "HINDI", "KANNADA" })
	void isTranslated(Language language) {
		assertThat(AssistantDown.text(language)).isNotEqualTo(AssistantDown.text(Language.ENGLISH));
	}

}
