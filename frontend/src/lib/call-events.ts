/** What the voice agent tells the caller's screen during a call, checked before it is used. */

export type AgentState = "listening" | "thinking" | "speaking";
export type EndReason = "hangup" | "left" | "silence" | "time" | "closed" | "handoff" | "error";

export type CallEvent =
  | { type: "ready"; simulatedSpeech: boolean }
  | { type: "state"; state: AgentState }
  | { type: "caption"; role: "patient"; text: string }
  | { type: "caption"; role: "assistant"; text: string; awaitingConfirmation: boolean; emergency: boolean; status: "ACTIVE" | "HANDOFF" | "ENDED" }
  | { type: "unheard" }
  | { type: "ended"; reason: EndReason };

const STATES = new Set<string>(["listening", "thinking", "speaking"]);
const REASONS = new Set<string>(["hangup", "left", "silence", "time", "closed", "handoff", "error"]);
const STATUSES = new Set<string>(["ACTIVE", "HANDOFF", "ENDED"]);

export function readEvent(message: unknown): CallEvent | undefined {
  if (typeof message !== "object" || message === null) {
    return undefined;
  }
  const m = message as Record<string, unknown>;
  switch (m.type) {
    case "ready":
      return { type: "ready", simulatedSpeech: m.simulatedSpeech === true };
    case "state":
      return typeof m.state === "string" && STATES.has(m.state) ? { type: "state", state: m.state as AgentState } : undefined;
    case "caption":
      if (typeof m.text !== "string" || !m.text) {
        return undefined;
      }
      if (m.role === "patient") {
        return { type: "caption", role: "patient", text: m.text };
      }
      if (m.role === "assistant") {
        return {
          type: "caption",
          role: "assistant",
          text: m.text,
          awaitingConfirmation: m.awaitingConfirmation === true,
          emergency: m.emergency === true,
          status: typeof m.status === "string" && STATUSES.has(m.status) ? (m.status as "ACTIVE") : "ACTIVE",
        };
      }
      return undefined;
    case "unheard":
      return { type: "unheard" };
    case "ended":
      return { type: "ended", reason: typeof m.reason === "string" && REASONS.has(m.reason) ? (m.reason as EndReason) : "error" };
    default:
      return undefined;
  }
}
