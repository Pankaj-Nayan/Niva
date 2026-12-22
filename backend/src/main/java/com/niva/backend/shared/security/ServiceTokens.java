package com.niva.backend.shared.security;

/**
 * Names used in tokens between the backend and its AI services. The backend signs both kinds with
 * the key it also uses for users; the audience keeps them apart, so a token for one purpose is
 * rejected everywhere else.
 */
public final class ServiceTokens {

	/** Lets an AI service call {@code /api/v1/ai-tools/**}. */
	public static final String AUDIENCE_TOOLS = "niva-ai-tools";

	/** Lets the backend call an AI service. */
	public static final String AUDIENCE_AI = "niva-ai";

	public static final String SCOPE_CLAIM = "scope";

	public static final String SCOPE_TOOLS = "ai-tools";

	public static final String SCOPE_CHAT = "receptionist-chat";

	/** The conversation a token was issued for. */
	public static final String SESSION_ID = "session_id";

	private ServiceTokens() {
	}

}
