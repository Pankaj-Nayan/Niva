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
 * Niva in the arch of the reception, from the waist up, with a greeting in the three languages.
 * "large" on the entrance, "small" in the call card of Talk to Niva, where the greetings are around the call button
 * instead of in her bubble.
 *
 * The still is there at once. Where the device can afford it, the 3D model is loaded once the page is idle and
 * replaces the still in the same box, so nothing moves. When she appears, and whenever the greeting shows again,
 * she waves and her mouth moves; it also moves while Niva speaks (an answer read aloud, the assistant on a call).
 * Her eyes and head turn towards the pointer. A visitor who asks for less motion, also while she is there, gets the
 * still, which does none of this.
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

    const calm = window.matchMedia("(prefers-reduced-motion: reduce)");
    const calmDown = () => {
      if (calm.matches) {
        left = true;
        scene?.stop();
        scene = undefined;
        setLive(false);
        setWaving(false);
        setGreeting(true);
      }
    };
    calm.addEventListener("change", calmDown);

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
      calm.removeEventListener("change", calmDown);
      document.removeEventListener("visibilitychange", visibility);
      scene?.stop();
    };
  }, []);

  const small = size === "small";
  return (
    <figure className={`relative ${className}`}>
      {/* The arch of the reception: a fixed shape, so the model takes exactly the still's place. Both fill its height,
          and a narrower arch cuts the sides, so one still fits the wide arch on a phone and the tall one on a desktop. */}
      <div className={`relative w-full overflow-hidden border border-white/80 bg-gradient-to-br from-[#c4f0fd] to-[#9fe6fd] shadow-card ${small ? "aspect-[4/5] [border-radius:50%_50%_1.25rem_1.25rem/40%_40%_1.25rem_1.25rem]" : "aspect-[21/20] md:aspect-[4/5] [border-radius:50%_50%_2.25rem_2.25rem/40%_40%_2.25rem_2.25rem]"}`}>
        <Image src={RECEPTIONIST_STILL} alt={alt} fill sizes={small ? "11rem" : "(min-width: 768px) 26rem, 20rem"} unoptimized priority className={`object-cover transition-opacity duration-500 ${live ? "opacity-0" : ""}`} />
        {RECEPTIONIST_MODEL && (
          <canvas ref={canvas} aria-hidden="true" data-live={live || undefined} data-waving={waving || undefined} className="absolute inset-0 size-full opacity-0 transition-opacity duration-500 data-live:opacity-100" />
        )}
        {bubble && (
          <p
            aria-hidden="true"
            className={`absolute inset-x-0 bottom-4 mx-auto flex w-fit items-center gap-2 rounded-full border border-white/90 bg-[#dcf6ff]/95 px-4 py-1.5 text-sm font-medium whitespace-nowrap text-navy shadow-card transition-opacity duration-700 ${greeting ? "opacity-100" : "opacity-0"}`}
          >
            <svg viewBox="0 0 24 24" className="size-4 fill-none stroke-accent stroke-2 [stroke-linecap:round] [stroke-linejoin:round]">
              <path d="M12 20S4.500 15.500 4.500 10A4.200 4.200 0 0 1 12 7.300 4.200 4.200 0 0 1 19.500 10c0 5.500-7.500 10-7.500 10z" />
            </svg>
            <span>
              <span lang="kn">ನಮಸ್ಕಾರ</span> · <span lang="hi">नमस्ते</span> · <span lang="en">Hello</span>
            </span>
          </p>
        )}
      </div>
    </figure>
  );
}
