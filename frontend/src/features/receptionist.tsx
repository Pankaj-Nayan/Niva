"use client";

import Image from "next/image";
import { useEffect, useRef, useState } from "react";

import { readDevice, RECEPTIONIST_MODEL, shows3d } from "@/features/receptionist-model";

/**
 * Niva at the reception desk, with a greeting in the three languages. Decoration: screen readers skip it, as
 * the page says the same in words. The image is there at once; the 3D model, if any, replaces it once loaded.
 */
export function Receptionist({ alt, className = "" }: { alt: string; className?: string }) {
  const canvas = useRef<HTMLCanvasElement>(null);
  const [live, setLive] = useState(false);

  useEffect(() => {
    const model = RECEPTIONIST_MODEL;
    if (!canvas.current || !shows3d(model, readDevice())) {
      return;
    }
    const target = canvas.current;
    let stop: (() => void) | undefined;
    let left = false;
    // After the page is usable: three.js is a separate download.
    const later = window.requestIdleCallback ?? ((run: () => void) => window.setTimeout(run, 1500));
    later(() => {
      import("@/features/receptionist-scene")
        .then(({ startReceptionist }) => startReceptionist(target, model))
        .then((end) => {
          if (left) {
            end();
          } else {
            stop = end;
            setLive(true);
          }
        })
        .catch(() => {
          // The image stays.
        });
    });
    return () => {
      left = true;
      stop?.();
    };
  }, []);

  return (
    <figure aria-hidden="true" className={`relative ${className}`}>
      <p className="glass absolute top-0 left-0 z-10 rounded-2xl rounded-bl-sm px-4 py-2 text-lg font-medium text-gentian-deep shadow-sm md:text-xl">
        <span lang="kn">ನಮಸ್ಕಾರ</span> · <span lang="hi">नमस्ते</span> · <span lang="en">Hello</span>
      </p>
      <Image src="/avatar/niva-receptionist.svg" alt={alt} width={360} height={400} unoptimized priority hidden={live} className="h-full w-full object-contain object-bottom" />
      {RECEPTIONIST_MODEL && <canvas ref={canvas} hidden={!live} className="h-full w-full" />}
    </figure>
  );
}
