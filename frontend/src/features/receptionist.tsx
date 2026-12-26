"use client";

import Image from "next/image";
import { useEffect, useRef, useState } from "react";

import { readDevice, RECEPTIONIST_MODEL, RECEPTIONIST_STILL, shows3d } from "@/features/receptionist-model";
import { isNivaSpeaking, onNivaSpeaking } from "@/lib/niva-speaking";

/** How long Niva "says" the greeting once she is there. */
const GREETING_MS = 3200;
/** Away from the page at least this long, she greets again when the visitor comes back. */
const AWAY_MS = 20_000;

type Scene = Awaited<ReturnType<typeof import("@/features/receptionist-scene").startReceptionist>>;

/**
 * Niva in the arch of the reception, from her head to below the knees, with a greeting in the three languages.
 * "large" on the entrance, "small" in the call card of Talk to Niva, where the greetings are around the call button
 * instead of in her bubble.
 *
 * The still is there at once. Where the device can afford it, the 3D model is loaded once the page is idle and
 * replaces the still in the same box, so nothing moves. When she appears, and whenever the greeting shows again,
 * she waves and her mouth moves; it also moves while Niva speaks (an answer read aloud, the assistant on a call).
 * The canvas is decoration for screen readers; the still keeps its alt text.
 */
export function Receptionist({ alt, className = "", size = "large", bubble = true }: { alt: string; className?: string; size?: "large" | "small"; bubble?: boolean }) {
  const canvas = useRef<HTMLCanvasElement>(null);
  const [live, setLive] = useState(false);
  const [greeting, setGreeting] = useState(true);
  const [waving, setWaving] = useState(false);

  useEffect(() => {
    const model = RECEPTIONIST_MODEL;
    const target = canvas.current;
    if (!target || !shows3d(model, readDevice())) {
      return;
    }
    let scene: Scene | undefined;
    let left = false;
    let greetingTalk = false;
    const timers = new Set<number>();
    const later = (run: () => void, ms: number) => {
      const id = window.setTimeout(() => {
        timers.delete(id);
        run();
      }, ms);
      timers.add(id);
    };
    const talk = () => scene?.setTalking(greetingTalk || isNivaSpeaking());

    let greetings = 0;
    /** The bubble, a wave and the mouth moving for as long as the bubble shows. A new greeting replaces one under way. */
    const greet = () => {
      if (!scene) {
        return;
      }
      const greeting = ++greetings;
      setGreeting(true);
      setWaving(true);
      later(() => greeting === greetings && setWaving(false), scene.wave());
      greetingTalk = true;
      talk();
      later(() => {
        if (greeting === greetings) {
          greetingTalk = false;
          talk();
          setGreeting(false);
        }
      }, GREETING_MS);
    };

    const stopListening = onNivaSpeaking(talk);
    let hiddenAt = 0;
    const visibility = () => {
      if (document.hidden) {
        hiddenAt = Date.now();
      } else if (hiddenAt && Date.now() - hiddenAt >= AWAY_MS) {
        greet();
      }
    };
    document.addEventListener("visibilitychange", visibility);

    // Only after the page is usable: three.js and the model are separate downloads.
    const idle = window.requestIdleCallback?.(start, { timeout: 4000 });
    const fallback = idle === undefined ? window.setTimeout(start, 1500) : undefined;

    function start() {
      import("@/features/receptionist-scene")
        .then(({ startReceptionist }) => startReceptionist(target!, model!))
        .then((started) => {
          if (left) {
            started.stop();
            return;
          }
          scene = started;
          setLive(true);
          greet();
        })
        .catch(() => {
          // The still stays.
        });
    }

    return () => {
      left = true;
      if (idle !== undefined) {
        window.cancelIdleCallback(idle);
      }
      window.clearTimeout(fallback);
      timers.forEach((id) => window.clearTimeout(id));
      stopListening();
      document.removeEventListener("visibilitychange", visibility);
      scene?.stop();
    };
  }, []);

  const small = size === "small";
  return (
    <figure className={`relative ${className}`}>
      {bubble && (
        <p
          aria-hidden="true"
          className={`glass absolute z-10 rounded-2xl font-medium whitespace-nowrap text-accent-deep shadow-sm transition-opacity duration-700 ${small ? "-top-3 right-0 rounded-br-sm px-2 py-0.5 text-xs" : "-top-3 -left-2 rounded-bl-sm px-4 py-2 text-lg md:text-xl"} ${greeting ? "opacity-100" : "opacity-0"}`}
        >
          <span lang="kn">ನಮಸ್ಕಾರ</span> · <span lang="hi">नमस्ते</span> · <span lang="en">Hello</span>
        </p>
      )}
      {/* The arch of the reception: a fixed shape, so the model takes exactly the still's place */}
      <div className={`relative aspect-[4/5] w-full overflow-hidden border border-white/80 bg-gradient-to-br from-[#c4f0fd] to-[#9fe6fd] shadow-card ${small ? "[border-radius:50%_50%_0.75rem_0.75rem/40%_40%_0.75rem_0.75rem]" : "[border-radius:50%_50%_2.25rem_2.25rem/40%_40%_2.25rem_2.25rem]"}`}>
        <Image src={RECEPTIONIST_STILL} alt={alt} fill sizes={small ? "7rem" : "(min-width: 768px) 24rem, 15rem"} unoptimized priority className={`object-cover transition-opacity duration-500 ${live ? "opacity-0" : ""}`} />
        {RECEPTIONIST_MODEL && (
          <canvas ref={canvas} aria-hidden="true" data-live={live || undefined} data-waving={waving || undefined} className="absolute inset-0 size-full opacity-0 transition-opacity duration-500 data-live:opacity-100" />
        )}
      </div>
    </figure>
  );
}
