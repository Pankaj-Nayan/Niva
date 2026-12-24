package com.niva.backend.receptionist.application;

import com.niva.backend.shared.i18n.Language;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class MessengerTextsTests {

	@ParameterizedTest
	@ValueSource(strings = { "YES", "yes", " Yes. ", "हाँ", "ಹೌದು", "ok!" })
	void agreementInEveryLanguage(String text) {
		assertThat(MessengerTexts.isYes(text)).isTrue();
	}

	@ParameterizedTest
	@ValueSource(strings = { "yes please book", "no", "", "y e s" })
	void onlyAPlainYesAgrees(String text) {
		assertThat(MessengerTexts.isYes(text)).isFalse();
	}

	@Test
	void stopAndLanguagesAreWholeMessagesOnly() {
		assertThat(MessengerTexts.isStop("stop")).isTrue();
		assertThat(MessengerTexts.isStop("/stop")).isTrue();
		assertThat(MessengerTexts.isStop("don't stop my medicine")).isFalse();
		assertThat(MessengerTexts.language("Hindi")).contains(Language.HINDI);
		assertThat(MessengerTexts.language("ಕನ್ನಡ")).contains(Language.KANNADA);
		assertThat(MessengerTexts.language("I speak Hindi")).isEmpty();
	}

	@Test
	void telegramLanguageCodes() {
		assertThat(MessengerTexts.ofCode("kn-IN")).contains(Language.KANNADA);
		assertThat(MessengerTexts.ofCode("hi")).contains(Language.HINDI);
		assertThat(MessengerTexts.ofCode("ta")).isEmpty();
		assertThat(MessengerTexts.ofCode(null)).isEmpty();
	}

	@ParameterizedTest
	@EnumSource(Language.class)
	void theNoticeSaysItIsAnAiAndHowToAgree(Language language) {
		assertThat(MessengerTexts.notice(language, "City Hospital")).contains("City Hospital", "AI", "108", "YES");
		assertThat(MessengerTexts.stopped(language, true)).contains("SMS", "YES");
		assertThat(MessengerTexts.stopped(language, false)).doesNotContain("SMS");
	}

}
