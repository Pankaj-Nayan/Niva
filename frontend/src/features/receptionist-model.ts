/**
 * The 3D model of Niva, the receptionist, served from frontend/public/avatar/.
 *
 * TODO(avatar): no model is shipped yet, so the page shows /avatar/niva-receptionist.svg. To turn the 3D
 * receptionist on:
 * 1. Put a VRM model whose licence allows this use in frontend/public/avatar/ (a headset is part of the look).
 *    Never a model whose licence is unknown.
 * 2. Credit it in docs/credits.md: name, author, source link, licence.
 * 3. Set the path below, such as "/avatar/niva.vrm".
 * 4. Allow `blob:` in img-src and connect-src in src/proxy.ts: three.js hands a model's textures to the
 *    browser as blob: URLs, which the content security policy blocks today. That loosens the policy a little
 *    and is a decision for whoever owns it; until it is made, the model fails to load and the image stays.
 */
export const RECEPTIONIST_MODEL: string | null = null;

export type Device = {
  webgl: boolean;
  reducedMotion: boolean;
  /** The browser asks to save data, or the connection is 2G-like. */
  slowNetwork: boolean;
  /** Few cores or little memory, as on a low-cost phone. */
  lowEnd: boolean;
};

/** Whether to load the 3D receptionist, which costs about a megabyte of code plus the model. */
export function shows3d(model: string | null, device: Device): model is string {
  return model !== null && device.webgl && !device.reducedMotion && !device.slowNetwork && !device.lowEnd;
}

type NetworkInformation = { saveData?: boolean; effectiveType?: string };

export function readDevice(): Device {
  const navigatorWithHints = navigator as Navigator & { connection?: NetworkInformation; deviceMemory?: number };
  const connection = navigatorWithHints.connection;
  let webgl = false;
  try {
    webgl = Boolean(document.createElement("canvas").getContext("webgl2"));
  } catch {
    // no WebGL
  }
  return {
    webgl,
    reducedMotion: window.matchMedia("(prefers-reduced-motion: reduce)").matches,
    slowNetwork: Boolean(connection?.saveData) || ["slow-2g", "2g", "3g"].includes(connection?.effectiveType ?? ""),
    lowEnd: (navigatorWithHints.deviceMemory ?? 8) < 4 || (navigator.hardwareConcurrency || 8) < 4,
  };
}
