/**
 * Niva, the receptionist: pixiv's sample model "VRM1_Constraint_Twist_Sample" (VRM Public License 1.0), with
 * its textures compressed. Source, licence and changes: docs/credits.md.
 */
export const RECEPTIONIST_MODEL: string | null = "/avatar/niva.vrm";

/** The same model, drawn once: shown until the model is ready, and instead of it where it would cost too much. */
export const RECEPTIONIST_STILL = "/avatar/niva-still.webp";

export type Device = {
  /** WebGL drawn by a graphics chip. Software WebGL counts as none: it freezes the page while drawing. */
  webgl: boolean;
  reducedMotion: boolean;
  /** The browser asks to save data, or the connection is 2G or 3G-like. */
  slowNetwork: boolean;
  /** Few cores or little memory, as on a low-cost phone. */
  lowEnd: boolean;
};

/** Whether to load the 3D receptionist: about 1 MB of code plus the model. */
export function shows3d(model: string | null, device: Device): model is string {
  return model !== null && device.webgl && !device.reducedMotion && !device.slowNetwork && !device.lowEnd;
}

type NetworkInformation = { saveData?: boolean; effectiveType?: string };

export function readDevice(): Device {
  const hints = navigator as Navigator & { connection?: NetworkInformation; deviceMemory?: number };
  let webgl = false;
  try {
    const gl = document.createElement("canvas").getContext("webgl2");
    webgl = gl !== null && !/swiftshader|llvmpipe|software|basic render/i.test(rendererOf(gl));
  } catch {
    // no WebGL
  }
  return {
    webgl,
    reducedMotion: window.matchMedia("(prefers-reduced-motion: reduce)").matches,
    slowNetwork: Boolean(hints.connection?.saveData) || ["slow-2g", "2g", "3g"].includes(hints.connection?.effectiveType ?? ""),
    lowEnd: (hints.deviceMemory ?? 8) < 4 || (navigator.hardwareConcurrency || 8) < 4,
  };
}

/** The name of the graphics chip, or of the software that stands in for one. */
function rendererOf(gl: WebGL2RenderingContext): string {
  const renderer = String(gl.getParameter(gl.RENDERER));
  if (renderer !== "WebKit WebGL") {
    return renderer; // Firefox gives the real name here
  }
  const info = gl.getExtension("WEBGL_debug_renderer_info"); // Chrome and Safari hide it behind this
  return info ? String(gl.getParameter(info.UNMASKED_RENDERER_WEBGL)) : renderer;
}
