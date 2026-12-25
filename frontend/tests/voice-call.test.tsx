import { act, renderHook } from "@testing-library/react";
import { describe, expect, test, vi } from "vitest";

import { useVoiceCall, type Caption } from "@/features/voice-call";
import type { patientApi } from "@/lib/api/client";
import { readEvent } from "@/lib/call-events";
import { isNivaSpeaking } from "@/lib/niva-speaking";
import type { CallHandlers, Connect } from "@/lib/call-line";

type Api = ReturnType<typeof patientApi>;

function apiAnswering(status: number, body: unknown): Api {
  const POST = vi.fn(async () => ({ data: status < 300 ? body : undefined, error: status >= 300 ? body : undefined, response: new Response(null, { status }) }));
  return { POST } as unknown as Api;
}

const STARTED = { url: "wss://livekit.test", token: "jwt", simulatedSpeech: false, maxSeconds: 900 };

function fakeLine() {
  let handlers: CallHandlers | undefined;
  const line = { send: vi.fn(async () => undefined), hangUp: vi.fn(async () => handlers?.onClosed()), startAudio: vi.fn(async () => undefined) };
  const connect: Connect = vi.fn(async (_url, _token, given) => {
    handlers = given;
    return line;
  });
  return { line, connect, agent: (message: unknown) => act(() => handlers?.onMessage(message)) };
}

describe("events from the voice agent", () => {
  test("are checked before they are used", () => {
    expect(readEvent({ type: "state", state: "speaking" })).toEqual({ type: "state", state: "speaking" });
    expect(readEvent({ type: "state", state: "dancing" })).toBeUndefined();
    expect(readEvent({ type: "caption", role: "staff", text: "x" })).toBeUndefined();
    expect(readEvent({ type: "caption", role: "patient", text: "" })).toBeUndefined();
    expect(readEvent({ type: "caption", role: "assistant", text: "Hi", status: "WHATEVER" })).toMatchObject({ status: "ACTIVE", emergency: false });
    expect(readEvent({ type: "ended", reason: "boom" })).toEqual({ type: "ended", reason: "error" });
    expect(readEvent("ended")).toBeUndefined();
    expect(readEvent(null)).toBeUndefined();
  });
});

describe("a voice call", () => {
  test("joins the room, shows what is said and what the voice does, and hangs up", async () => {
    const { line, connect, agent } = fakeLine();
    const captions: Caption[] = [];
    const { result } = renderHook(() => useVoiceCall({ api: apiAnswering(200, STARTED), onCaption: (c) => captions.push(c), onExpired: vi.fn(), connect }));
    await act(() => result.current.start());
    expect(connect).toHaveBeenCalledWith("wss://livekit.test", "jwt", expect.anything());
    expect(result.current.phase).toBe("live");
    expect(result.current.active).toBe(true);

    agent({ type: "ready", simulatedSpeech: false });
    agent({ type: "state", state: "thinking" });
    expect(result.current.agent).toBe("thinking");
    agent({ type: "caption", role: "patient", text: "Hello" });
    agent({ type: "caption", role: "assistant", text: "Hi", awaitingConfirmation: true, emergency: false, status: "ACTIVE" });
    expect(captions.map((c) => c.text)).toEqual(["Hello", "Hi"]);

    act(() => result.current.say("Book for Monday"));
    act(() => result.current.press("repeat"));
    expect(line.send).toHaveBeenCalledWith({ type: "text", text: "Book for Monday" });
    expect(line.send).toHaveBeenCalledWith({ type: "key", key: "repeat" });

    await act(() => result.current.hangUp());
    expect(line.send).toHaveBeenLastCalledWith({ type: "hangup" });
    expect(line.hangUp).toHaveBeenCalled();
    expect(result.current).toMatchObject({ phase: "ended", ended: "hangup", active: false });
  });

  test("Niva's mouth moves while the assistant speaks on the call, and stops when the call ends", async () => {
    const { connect, agent } = fakeLine();
    const { result } = renderHook(() => useVoiceCall({ api: apiAnswering(200, STARTED), onCaption: vi.fn(), onExpired: vi.fn(), connect }));
    await act(() => result.current.start());
    agent({ type: "state", state: "speaking" });
    expect(isNivaSpeaking()).toBe(true);
    agent({ type: "state", state: "listening" });
    expect(isNivaSpeaking()).toBe(false);
    agent({ type: "state", state: "speaking" });
    await act(() => result.current.hangUp());
    expect(isNivaSpeaking()).toBe(false);
  });

  test("ends when the agent ends it, with the reason", async () => {
    const { line, connect, agent } = fakeLine();
    const { result } = renderHook(() => useVoiceCall({ api: apiAnswering(200, STARTED), onCaption: vi.fn(), onExpired: vi.fn(), connect }));
    await act(() => result.current.start());
    agent({ type: "ended", reason: "silence" });
    expect(result.current).toMatchObject({ phase: "ended", ended: "silence" });
    expect(line.hangUp).toHaveBeenCalled();
  });

  test("shows that speech is simulated without a key", async () => {
    const { connect } = fakeLine();
    const { result } = renderHook(() =>
      useVoiceCall({ api: apiAnswering(200, { ...STARTED, simulatedSpeech: true }), onCaption: vi.fn(), onExpired: vi.fn(), connect }),
    );
    await act(() => result.current.start());
    expect(result.current.simulated).toBe(true);
  });

  test.each([
    [503, "unavailable"],
    [409, "unavailable"],
    [429, "limit"],
  ])("explains a refused call (%i)", async (status, problem) => {
    const { connect } = fakeLine();
    const { result } = renderHook(() => useVoiceCall({ api: apiAnswering(status, { detail: "no" }), onCaption: vi.fn(), onExpired: vi.fn(), connect }));
    await act(() => result.current.start());
    expect(result.current).toMatchObject({ phase: "idle", problem, active: false });
    expect(connect).not.toHaveBeenCalled();
  });

  test("an expired token restarts the chat", async () => {
    const onExpired = vi.fn();
    const { result } = renderHook(() => useVoiceCall({ api: apiAnswering(401, {}), onCaption: vi.fn(), onExpired, connect: vi.fn() }));
    await act(() => result.current.start());
    expect(onExpired).toHaveBeenCalled();
  });

  test.each([
    [new DOMException("denied", "NotAllowedError"), "microphone"],
    [new Error("timeout"), "failed"],
  ])("explains a call that can't connect", async (error, problem) => {
    const connect: Connect = vi.fn(async () => {
      throw error;
    });
    const { result } = renderHook(() => useVoiceCall({ api: apiAnswering(200, STARTED), onCaption: vi.fn(), onExpired: vi.fn(), connect }));
    await act(() => result.current.start());
    expect(result.current).toMatchObject({ phase: "idle", problem });
  });

  test("leaving the page hangs up", async () => {
    const { line, connect } = fakeLine();
    const { result, unmount } = renderHook(() => useVoiceCall({ api: apiAnswering(200, STARTED), onCaption: vi.fn(), onExpired: vi.fn(), connect }));
    await act(() => result.current.start());
    unmount();
    expect(line.hangUp).toHaveBeenCalled();
  });
});

describe("the page policy", () => {
  test("lets pages reach the call server only with the voice option", async () => {
    const { callOrigins } = await import("@/lib/voice-flag");
    vi.stubEnv("NIVA_LIVEKIT_URL", "wss://calls.example.com");
    vi.stubEnv("NIVA_VOICE_ENABLED", "true");
    expect(callOrigins()).toBe("wss://calls.example.com https://calls.example.com");
    vi.stubEnv("NIVA_LIVEKIT_URL", "https://calls.example.com");
    expect(callOrigins()).toBe("");
    vi.stubEnv("NIVA_LIVEKIT_URL", "not a url");
    expect(callOrigins()).toBe("");
    vi.stubEnv("NIVA_LIVEKIT_URL", "wss://calls.example.com");
    vi.stubEnv("NIVA_VOICE_ENABLED", "false");
    expect(callOrigins()).toBe("");
  });
});
