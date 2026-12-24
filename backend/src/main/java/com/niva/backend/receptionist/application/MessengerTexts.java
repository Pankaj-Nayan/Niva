package com.niva.backend.receptionist.application;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.niva.backend.shared.i18n.Language;

/**
 * What Niva itself writes on WhatsApp and Telegram, before and around the assistant's answers. The notice is what users
 * agree to: change {@link com.niva.backend.receptionist.domain.Consent#MESSENGER_NOTICE} when its meaning changes.
 */
final class MessengerTexts {

	private static final Set<String> YES = Set.of("YES", "Y", "OK", "AGREE", "हाँ", "हां", "ಹೌದು", "ಸರಿ");

	private static final Set<String> STOP = Set.of("STOP", "/STOP", "UNSUBSCRIBE", "STOPALL", "बंद", "ನಿಲ್ಲಿಸಿ");

	private static final Map<String, Language> LANGUAGES = Map.of("ENGLISH", Language.ENGLISH, "HINDI", Language.HINDI,
			"हिंदी", Language.HINDI, "हिन्दी", Language.HINDI, "KANNADA", Language.KANNADA, "ಕನ್ನಡ", Language.KANNADA);

	private MessengerTexts() {
	}

	static boolean isYes(String text) {
		return YES.contains(word(text));
	}

	static boolean isStop(String text) {
		return STOP.contains(word(text));
	}

	static Optional<Language> language(String text) {
		return Optional.ofNullable(LANGUAGES.get(word(text)));
	}

	/** Telegram's language_code, such as {@code hi} or {@code kn-IN}. */
	static Optional<Language> ofCode(String code) {
		if (code == null) {
			return Optional.empty();
		}
		String language = code.toLowerCase(Locale.ROOT).split("-")[0];
		for (Language candidate : Language.values()) {
			if (candidate.code().equals(language)) {
				return Optional.of(candidate);
			}
		}
		return Optional.empty();
	}

	private static String word(String text) {
		return (text == null) ? "" : text.strip().replaceAll("[.!।]+$", "").toUpperCase(Locale.ROOT);
	}

	static String notice(Language language, String hospital) {
		return switch (language) {
			case ENGLISH -> "Hello! This is the automatic assistant of " + hospital + ". It is an AI: it can make "
					+ "mistakes and gives no medical advice. In an emergency, call 108. The hospital keeps your "
					+ "messages. Reply YES to continue. For another language, write HINDI or KANNADA.";
			case HINDI -> "नमस्ते! यह " + hospital + " का स्वचालित सहायक है। यह एक AI है: इससे गलती हो सकती है और "
					+ "यह कोई चिकित्सा सलाह नहीं देता। आपातकाल में 108 पर कॉल करें। आपके संदेश अस्पताल के पास रहते "
					+ "हैं। आगे बढ़ने के लिए YES या हाँ लिखें। दूसरी भाषा के लिए ENGLISH या KANNADA लिखें।";
			case KANNADA -> "ನಮಸ್ಕಾರ! ಇದು " + hospital + " ನ ಸ್ವಯಂಚಾಲಿತ ಸಹಾಯಕ. ಇದು AI: ತಪ್ಪುಗಳಾಗಬಹುದು ಮತ್ತು ಇದು "
					+ "ವೈದ್ಯಕೀಯ ಸಲಹೆ ನೀಡುವುದಿಲ್ಲ. ತುರ್ತು ಸಂದರ್ಭದಲ್ಲಿ 108 ಗೆ ಕರೆ ಮಾಡಿ. ನಿಮ್ಮ ಸಂದೇಶಗಳನ್ನು ಆಸ್ಪತ್ರೆ "
					+ "ಇರಿಸಿಕೊಳ್ಳುತ್ತದೆ. ಮುಂದುವರಿಯಲು YES ಅಥವಾ ಹೌದು ಎಂದು ಬರೆಯಿರಿ. ಬೇರೆ ಭಾಷೆಗೆ ENGLISH ಅಥವಾ HINDI ಎಂದು "
					+ "ಬರೆಯಿರಿ.";
		};
	}

	static String agreed(Language language) {
		return switch (language) {
			case ENGLISH -> "Thank you. How can I help you?";
			case HINDI -> "धन्यवाद। मैं आपकी क्या मदद कर सकता हूँ?";
			case KANNADA -> "ಧನ್ಯವಾದಗಳು. ನಾನು ನಿಮಗೆ ಹೇಗೆ ಸಹಾಯ ಮಾಡಲಿ?";
		};
	}

	/** Telegram, before the user shared their number. */
	static String shareToReachAppointments(Language language) {
		return switch (language) {
			case ENGLISH -> "To see or book your appointments, first share your number with the button below.";
			case HINDI -> "अपनी अपॉइंटमेंट देखने या बुक करने के लिए पहले नीचे दिए बटन से अपना नंबर साझा करें।";
			case KANNADA -> "ನಿಮ್ಮ ಅಪಾಯಿಂಟ್‌ಮೆಂಟ್‌ಗಳನ್ನು ನೋಡಲು ಅಥವಾ ಬುಕ್ ಮಾಡಲು, ಮೊದಲು ಕೆಳಗಿನ ಬಟನ್ ಮೂಲಕ ನಿಮ್ಮ ಸಂಖ್ಯೆಯನ್ನು "
					+ "ಹಂಚಿಕೊಳ್ಳಿ.";
		};
	}

	static String shareButton(Language language) {
		return switch (language) {
			case ENGLISH -> "Share my number";
			case HINDI -> "मेरा नंबर साझा करें";
			case KANNADA -> "ನನ್ನ ಸಂಖ್ಯೆ ಹಂಚಿಕೊಳ್ಳಿ";
		};
	}

	static String numberConfirmed(Language language) {
		return switch (language) {
			case ENGLISH -> "Thank you, your number is confirmed. You can now ask about your appointments.";
			case HINDI -> "धन्यवाद, आपके नंबर की पुष्टि हो गई। अब आप अपनी अपॉइंटमेंट के बारे में पूछ सकते हैं।";
			case KANNADA -> "ಧನ್ಯವಾದಗಳು, ನಿಮ್ಮ ಸಂಖ್ಯೆ ದೃಢೀಕರಿಸಲಾಗಿದೆ. ಈಗ ನಿಮ್ಮ ಅಪಾಯಿಂಟ್‌ಮೆಂಟ್‌ಗಳ ಬಗ್ಗೆ ಕೇಳಬಹುದು.";
		};
	}

	static String shareYourOwn(Language language) {
		return switch (language) {
			case ENGLISH -> "Please share your own number, with the button below.";
			case HINDI -> "कृपया नीचे दिए बटन से अपना ही नंबर साझा करें।";
			case KANNADA -> "ದಯವಿಟ್ಟು ಕೆಳಗಿನ ಬಟನ್ ಮೂಲಕ ನಿಮ್ಮದೇ ಸಂಖ್ಯೆಯನ್ನು ಹಂಚಿಕೊಳ್ಳಿ.";
		};
	}

	/** @param whatsApp the hospital then sends appointment messages by SMS */
	static String stopped(Language language, boolean whatsApp) {
		String sms = !whatsApp ? "" : switch (language) {
			case ENGLISH -> " Appointment messages will come by SMS.";
			case HINDI -> " अपॉइंटमेंट के संदेश SMS से आएँगे।";
			case KANNADA -> " ಅಪಾಯಿಂಟ್‌ಮೆಂಟ್ ಸಂದೇಶಗಳು SMS ಮೂಲಕ ಬರುತ್ತವೆ.";
		};
		return switch (language) {
			case ENGLISH -> "This assistant won't answer you any more." + sms + " Write YES to start again.";
			case HINDI -> "यह सहायक अब आपको जवाब नहीं देगा।" + sms + " फिर से शुरू करने के लिए YES लिखें।";
			case KANNADA -> "ಈ ಸಹಾಯಕ ಇನ್ನು ನಿಮಗೆ ಉತ್ತರಿಸುವುದಿಲ್ಲ." + sms + " ಮತ್ತೆ ಪ್ರಾರಂಭಿಸಲು YES ಎಂದು ಬರೆಯಿರಿ.";
		};
	}

	static String languageChanged(Language language) {
		return switch (language) {
			case ENGLISH -> "I'll write in English now.";
			case HINDI -> "अब मैं हिंदी में लिखूँगा।";
			case KANNADA -> "ಇನ್ನು ಮುಂದೆ ನಾನು ಕನ್ನಡದಲ್ಲಿ ಬರೆಯುತ್ತೇನೆ.";
		};
	}

	static String handedOff(Language language) {
		return switch (language) {
			case ENGLISH -> "A member of the hospital's staff has taken over this conversation and will call you.";
			case HINDI -> "अस्पताल के एक कर्मचारी ने यह बातचीत संभाल ली है और वे आपको कॉल करेंगे।";
			case KANNADA -> "ಆಸ್ಪತ್ರೆಯ ಸಿಬ್ಬಂದಿಯೊಬ್ಬರು ಈ ಸಂಭಾಷಣೆಯನ್ನು ವಹಿಸಿಕೊಂಡಿದ್ದಾರೆ ಮತ್ತು ನಿಮಗೆ ಕರೆ ಮಾಡುತ್ತಾರೆ.";
		};
	}

	static String unavailable(Language language) {
		return switch (language) {
			case ENGLISH -> "The assistant isn't available right now. Please call the hospital.";
			case HINDI -> "सहायक अभी उपलब्ध नहीं है। कृपया अस्पताल को कॉल करें।";
			case KANNADA -> "ಸಹಾಯಕ ಈಗ ಲಭ್ಯವಿಲ್ಲ. ದಯವಿಟ್ಟು ಆಸ್ಪತ್ರೆಗೆ ಕರೆ ಮಾಡಿ.";
		};
	}

	static String tooMany(Language language) {
		return switch (language) {
			case ENGLISH -> "You have sent many messages. Please wait a little and try again.";
			case HINDI -> "आपने बहुत सारे संदेश भेजे हैं। कृपया थोड़ी देर बाद फिर कोशिश करें।";
			case KANNADA -> "ನೀವು ಹಲವು ಸಂದೇಶಗಳನ್ನು ಕಳುಹಿಸಿದ್ದೀರಿ. ಸ್ವಲ್ಪ ಸಮಯದ ನಂತರ ಮತ್ತೆ ಪ್ರಯತ್ನಿಸಿ.";
		};
	}

	static String failed(Language language) {
		return switch (language) {
			case ENGLISH -> "Sorry, I couldn't answer just now. Please try again in a few minutes.";
			case HINDI -> "माफ़ कीजिए, मैं अभी जवाब नहीं दे सका। कृपया कुछ मिनट बाद फिर कोशिश करें।";
			case KANNADA -> "ಕ್ಷಮಿಸಿ, ಈಗ ಉತ್ತರಿಸಲು ಸಾಧ್ಯವಾಗಲಿಲ್ಲ. ಕೆಲವು ನಿಮಿಷಗಳ ನಂತರ ಮತ್ತೆ ಪ್ರಯತ್ನಿಸಿ.";
		};
	}

	static String textOnly(Language language) {
		return switch (language) {
			case ENGLISH -> "I can only read text messages.";
			case HINDI -> "मैं केवल लिखे हुए संदेश पढ़ सकता हूँ।";
			case KANNADA -> "ನಾನು ಬರಹದ ಸಂದೇಶಗಳನ್ನು ಮಾತ್ರ ಓದಬಲ್ಲೆ.";
		};
	}

}
