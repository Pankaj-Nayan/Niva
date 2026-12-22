/** On the server only. Read at runtime, so one build serves installations with and without voice. */
export const voiceEnabled = () => process.env.NIVA_VOICE_ENABLED === "true";
