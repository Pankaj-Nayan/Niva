/** The connection to a voice call, through LiveKit. Loaded only when a call starts. */

export const TOPIC = "niva-call";

export type CallHandlers = {
  onMessage: (message: unknown) => void;
  onClosed: () => void;
  onAudioBlocked: () => void;
};

export type CallLine = {
  send: (message: object) => Promise<void>;
  hangUp: () => Promise<void>;
  /** After a tap, if the browser didn't let the voice play on its own. */
  startAudio: () => Promise<void>;
};

export type Connect = (url: string, token: string, handlers: CallHandlers) => Promise<CallLine>;

const CONNECT_TIMEOUT_MS = 15_000;

export const connectLiveKit: Connect = async (url, token, handlers) => {
  const { Room, RoomEvent, Track } = await import("livekit-client");
  const room = new Room({ adaptiveStream: false, dynacast: false });
  const players: HTMLMediaElement[] = [];
  room
    .on(RoomEvent.TrackSubscribed, (track) => {
      if (track.kind === Track.Kind.Audio) {
        const element = track.attach();
        element.hidden = true;
        document.body.append(element);
        players.push(element);
      }
    })
    .on(RoomEvent.DataReceived, (payload, participant, _kind, topic) => {
      if (topic !== TOPIC || !participant) {
        return;
      }
      try {
        handlers.onMessage(JSON.parse(new TextDecoder().decode(payload)));
      } catch {
        // not for us
      }
    })
    .on(RoomEvent.AudioPlaybackStatusChanged, (playing) => {
      if (!playing) {
        handlers.onAudioBlocked();
      }
    })
    .on(RoomEvent.Disconnected, () => {
      players.forEach((element) => element.remove());
      handlers.onClosed();
    });
  let timer: ReturnType<typeof setTimeout> | undefined;
  try {
    await Promise.race([
      room.connect(url, token),
      new Promise((_, reject) => {
        timer = setTimeout(() => reject(new Error("timeout")), CONNECT_TIMEOUT_MS);
      }),
    ]);
    // The browser's echo cancellation keeps the voice from hearing itself.
    await room.localParticipant.setMicrophoneEnabled(true, { echoCancellation: true, noiseSuppression: true, autoGainControl: true });
  } catch (error) {
    await room.disconnect();
    throw error;
  } finally {
    clearTimeout(timer);
  }
  if (!room.canPlaybackAudio) {
    handlers.onAudioBlocked();
  }
  return {
    send: (message) => room.localParticipant.publishData(new TextEncoder().encode(JSON.stringify(message)), { reliable: true, topic: TOPIC }),
    hangUp: () => room.disconnect(),
    startAudio: () => room.startAudio(),
  };
};
