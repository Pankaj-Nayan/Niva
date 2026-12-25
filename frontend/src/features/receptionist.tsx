"use client";

import Image from "next/image";
import { useEffect, useRef, useState } from "react";

import { readDevice, RECEPTIONIST_MODEL, RECEPTIONIST_STILL, shows3d } from "@/features/receptionist-model";

/** How long Niva "says" the greeting once she is there. */
const GREETING_MS = 3200;

/**
 * Niva in the arch of the reception, head and shoulders, with a greeting in the three languages.
 *
 * The still is there at once. Where the device can afford it, the 3D model is loaded once the page is idle and
 * replaces the still in the same box, so nothing moves. The canvas is decoration for screen readers; the still
 * keeps its alt text.
 */
export function Receptionist({ alt, className = "" }: { alt: string; className?: string }) {
  const canvas = useRef<HTMLCanvasElement>(null);
  const [live, setLive] = useState(false);
  const [greeting, setGreeting] = useState(true);

  useEffect(() => {
    const model = RECEPTIONIST_MODEL;
    const target = canvas.current;
    if (!target || !shows3d(model, readDevice())) {
      return;
    }
    let scene: { setTalking(talking: boolean): void; stop(): void } | undefined;
    let left = false;
    let quiet: number | undefined;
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
          started.setTalking(true);
          quiet = window.setTimeout(() => {
            started.setTalking(false);
            setGreeting(false);
          }, GREETING_MS);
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
      window.clearTimeout(quiet);
      scene?.stop();
    };
  }, []);

  return (
    <figure className={`relative ${className}`}>
      <p aria-hidden="true" className={`glass absolute -top-3 -left-2 z-10 rounded-2xl rounded-bl-sm px-4 py-2 text-lg font-medium text-accent-deep shadow-sm transition-opacity duration-700 md:text-xl ${greeting ? "opacity-100" : "opacity-0"}`}>
        <span lang="kn">ನಮಸ್ಕಾರ</span> · <span lang="hi">नमस्ते</span> · <span lang="en">Hello</span>
      </p>
      {/* The arch of the reception: a fixed shape, so the model takes exactly the still's place */}
      <div className="relative aspect-[4/5] w-full overflow-hidden rounded-t-full rounded-b-[2rem] border border-white/80 bg-gradient-to-b from-[#d4f4fb] to-[#97d9f0] shadow-card">
        <Image src={RECEPTIONIST_STILL} alt={alt} fill sizes="(min-width: 768px) 24rem, 15rem" unoptimized priority className={`object-cover transition-opacity duration-500 ${live ? "opacity-0" : ""}`} />
        {RECEPTIONIST_MODEL && <canvas ref={canvas} aria-hidden="true" data-live={live || undefined} className="absolute inset-0 size-full opacity-0 transition-opacity duration-500 data-live:opacity-100" />}
      </div>
    </figure>
  );
}
