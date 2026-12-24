package com.niva.backend.receptionist.application;

import com.niva.backend.receptionist.application.AiReceptionistClient.AiReply;
import com.niva.backend.shared.i18n.Language;

/**
 * What a patient gets when the assistant can't answer: the model's key fails, its provider is down, or the AI
 * service can't be reached. The conversation goes to staff, who call the patient back, so a patient is never left
 * with "try again". The caller's words were not checked for urgency, so the text names the emergency number.
 */
final class AssistantDown {

	static final String HANDOFF_REASON = "The assistant was not available";

	private AssistantDown() {
	}

	static AiReply reply(Language language) {
		return new AiReply(text(language), null, false, true, HANDOFF_REASON, null, null, null, null, null);
	}

	static String text(Language language) {
		return switch (language) {
			case ENGLISH -> "The assistant isn't working right now, so your message has gone to the hospital's staff. "
					+ "Someone will call you. If this is an emergency, call 112 now.";
			case HINDI -> "सहायक अभी काम नहीं कर रहा है, इसलिए आपका संदेश अस्पताल के कर्मचारियों को भेज दिया गया है। "
					+ "कोई आपको कॉल करेगा। अगर यह आपातकाल है, तो अभी 112 पर कॉल करें।";
			case KANNADA -> "ಸಹಾಯಕ ಈಗ ಕೆಲಸ ಮಾಡುತ್ತಿಲ್ಲ, ಆದ್ದರಿಂದ ನಿಮ್ಮ ಸಂದೇಶವನ್ನು ಆಸ್ಪತ್ರೆಯ ಸಿಬ್ಬಂದಿಗೆ ಕಳುಹಿಸಲಾಗಿದೆ. "
					+ "ಯಾರಾದರೂ ನಿಮಗೆ ಕರೆ ಮಾಡುತ್ತಾರೆ. ಇದು ತುರ್ತು ಪರಿಸ್ಥಿತಿಯಾಗಿದ್ದರೆ, ಈಗಲೇ 112 ಕ್ಕೆ ಕರೆ ಮಾಡಿ.";
		};
	}

}
