/** On the server only. Read at runtime, so one build serves installations with and without voice. */
export const voiceEnabled = () => process.env.NIVA_VOICE_ENABLED === "true";

/** Where pages may connect for voice calls: LiveKit's address, as WebSocket and as HTTP. Empty without one. */
export function callOrigins(): string {
  const address = process.env.NIVA_LIVEKIT_URL;
  if (!voiceEnabled() || !address) {
    return "";
  }
  try {
    const url = new URL(address);
    if (url.protocol !== "wss:" && url.protocol !== "ws:") {
      return "";
    }
    const http = url.protocol === "wss:" ? "https:" : "http:";
    return `${url.protocol}//${url.host} ${http}//${url.host}`;
  } catch {
    return "";
  }
}
