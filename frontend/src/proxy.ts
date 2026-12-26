import { NextResponse, type NextRequest } from "next/server";

import { API_URL } from "@/lib/api/config";
import { callOrigins, voiceEnabled } from "@/lib/voice-flag";

const dev = process.env.NODE_ENV === "development";

/**
 * Sets the content security policy, and which functions of the device the page may use. Scripts need
 * the nonce of their response, so injected markup can't run any. Next.js reads the nonce from the
 * request header and adds it to its own scripts.
 */
export function proxy(request: NextRequest) {
  const nonce = Buffer.from(crypto.getRandomValues(new Uint8Array(18))).toString("base64");
  // Hospitals show the patient chat on their own websites. It uses no cookie or login.
  const calls = callOrigins(); // LiveKit, for voice calls
  const framedBy = request.nextUrl.pathname.startsWith("/chat/") ? "https: http://localhost:*" : "'none'";
  const policy = [
    "default-src 'self'",
    `script-src 'self' 'nonce-${nonce}' 'strict-dynamic'${dev ? " 'unsafe-eval'" : ""}`,
    "style-src 'self' 'unsafe-inline'",
    "img-src 'self' data:",
    "font-src 'self'",
    `connect-src 'self' ${new URL(API_URL).origin}${dev ? " ws:" : ""}${calls ? ` ${calls}` : ""}`,
    "worker-src 'self'",
    "manifest-src 'self'",
    "object-src 'none'",
    "base-uri 'none'",
    "form-action 'self'",
    `frame-ancestors ${framedBy}`,
  ].join("; ");
  const headers = new Headers(request.headers);
  headers.set("Content-Security-Policy", policy);
  const response = NextResponse.next({ request: { headers } });
  response.headers.set("Content-Security-Policy", policy);
  const microphone = voiceEnabled() && /^\/(chat|care)\//.test(request.nextUrl.pathname) ? "(self)" : "()";
  // Blood Finder sorts by distance, on the device. Any page of the patient app can lead there without a new document.
  const position = request.nextUrl.pathname.startsWith("/care/") ? "(self)" : "()";
  response.headers.set("Permissions-Policy", `camera=(), microphone=${microphone}, geolocation=${position}`);
  return response;
}

export const config = {
  matcher: ["/((?!_next/static|widget.js|care-sw.js|icon.svg).*)"],
};
