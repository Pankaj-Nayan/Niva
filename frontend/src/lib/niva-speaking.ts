/**
 * Whether Niva is speaking right now, from any source: answers read aloud by the browser, or the assistant
 * talking on a call. The receptionist's figure listens, to move her mouth. Nothing is said or kept here.
 */

type Listener = (speaking: boolean) => void;

const sources = new Set<string>();
const listeners = new Set<Listener>();

export function isNivaSpeaking(): boolean {
  return sources.size > 0;
}

/** `source` names who speaks ("aloud", "call"), so one stopping doesn't silence the other. */
export function setNivaSpeaking(source: string, speaking: boolean) {
  const before = isNivaSpeaking();
  if (speaking) {
    sources.add(source);
  } else {
    sources.delete(source);
  }
  if (isNivaSpeaking() !== before) {
    for (const listener of listeners) {
      listener(isNivaSpeaking());
    }
  }
}

/** Returns a function that stops listening. */
export function onNivaSpeaking(listener: Listener): () => void {
  listeners.add(listener);
  return () => listeners.delete(listener);
}
