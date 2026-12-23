/**
 * Server-sent events read with fetch, because EventSource can't send the access token. Only what the
 * backend sends is handled: named events with data, and comments to keep the line open.
 */
export type ServerEvent = { event: string; data: string };

/** Splits what arrived so far into complete events, and the rest that has yet to be completed. */
export function parseEvents(received: string): { events: ServerEvent[]; rest: string } {
  const blocks = received.replace(/\r\n/g, "\n").split("\n\n");
  const rest = blocks.pop() ?? "";
  const events: ServerEvent[] = [];
  for (const block of blocks) {
    let event = "message";
    const data: string[] = [];
    for (const line of block.split("\n")) {
      if (line === "" || line.startsWith(":")) continue;
      const colon = line.indexOf(":");
      const field = colon < 0 ? line : line.slice(0, colon);
      const value = colon < 0 ? "" : line.slice(colon + 1).replace(/^ /, "");
      if (field === "event") event = value;
      else if (field === "data") data.push(value);
    }
    if (data.length > 0) events.push({ event, data: data.join("\n") });
  }
  return { events, rest };
}

/** Until the server ends the stream or the request is aborted. */
export async function readEvents(response: Response, onEvent: (event: ServerEvent) => void): Promise<void> {
  if (!response.body) return;
  const reader = response.body.pipeThrough(new TextDecoderStream()).getReader();
  let rest = "";
  for (;;) {
    const { value, done } = await reader.read();
    if (done) return;
    const parsed = parseEvents(rest + value);
    rest = parsed.rest;
    parsed.events.forEach(onEvent);
  }
}
