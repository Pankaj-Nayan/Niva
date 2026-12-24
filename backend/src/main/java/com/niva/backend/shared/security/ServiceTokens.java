package com.niva.backend.shared.security;

/**
 * Names used in tokens that don't belong to a user account: between the backend and its AI services,
 * and for patients on a hospital's website. The backend signs all of them with
 * the key it also uses for users; the audience keeps them apart, so a token for one purpose is
 * rejected everywhere else.
 */
public final class ServiceTokens {

	/** Lets an AI service call {@code /api/v1/ai-tools/**}. */
	public static final String AUDIENCE_TOOLS = "niva-ai-tools";

	/** Lets the backend call an AI service. */
	public static final String AUDIENCE_AI = "niva-ai";

	/**
	 * Lets a patient who verified their phone number use {@code /api/v1/patient-chat/**} and
	 * {@code /api/v1/my-care/**} until the conversation ends. Not a user account.
	 */
	public static final String AUDIENCE_PATIENT = "niva-patient";

	/** Lets the backend ask the voice agent to join a call. */
	public static final String AUDIENCE_VOICE = "niva-voice";

	public static final String SCOPE_CLAIM = "scope";

	public static final String SCOPE_TOOLS = "ai-tools";

	public static final String SCOPE_CHAT = "receptionist-chat";

	public static final String SCOPE_PATIENT_CHAT = "patient-chat";

	public static final String SCOPE_VOICE_CALL = "voice-call";

	/** The conversation a token was issued for. */
	public static final String SESSION_ID = "session_id";

	private ServiceTokens() {
	}

}
