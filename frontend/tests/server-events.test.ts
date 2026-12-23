import { describe, expect, it } from "vitest";

import { parseEvents, readEvents, type ServerEvent } from "@/lib/server-events";

describe("server-sent events", () => {
  it("reads named events as Spring sends them, and keeps what is incomplete", () => {
    const { events, rest } = parseEvents('event:ready\ndata:{}\n\n:keep-alive\n\nevent:urgent\ndata:{"sessionId":"s1"}\n\nevent:urg');
    expect(events).toEqual([
      { event: "ready", data: "{}" },
      { event: "urgent", data: '{"sessionId":"s1"}' },
    ]);
    expect(rest).toBe("event:urg");
  });

  it("accepts a space after the colon, CRLF and data over several lines", () => {
    expect(parseEvents("event: urgent\r\ndata: a\r\ndata: b\r\n\r\n").events).toEqual([{ event: "urgent", data: "a\nb" }]);
    expect(parseEvents("data:x\n\n").events).toEqual([{ event: "message", data: "x" }]);
  });

  it("puts events together across chunks", async () => {
    const chunks = ["event:urg", 'ent\ndata:{"a"', ":1}\n", "\n"];
    const body = new ReadableStream<Uint8Array>({
      start(controller) {
        chunks.forEach((chunk) => controller.enqueue(new TextEncoder().encode(chunk)));
        controller.close();
      },
    });
    const seen: ServerEvent[] = [];
    await readEvents(new Response(body), (event) => seen.push(event));
    expect(seen).toEqual([{ event: "urgent", data: '{"a":1}' }]);
  });
});
