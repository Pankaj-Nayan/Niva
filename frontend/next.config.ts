import type { NextConfig } from "next";

const apiUrl = process.env.NEXT_PUBLIC_API_URL ?? "http://localhost:8080";
const dev = process.env.NODE_ENV === "development";

const contentSecurityPolicy = (frameAncestors: string) => [
  "default-src 'self'",
  // Next.js puts its bootstrap data into inline scripts.
  `script-src 'self' 'unsafe-inline'${dev ? " 'unsafe-eval'" : ""}`,
  "style-src 'self' 'unsafe-inline'",
  "img-src 'self' data:",
  "font-src 'self'",
  `connect-src 'self' ${new URL(apiUrl).origin}${dev ? " ws:" : ""}`,
  "object-src 'none'",
  "base-uri 'self'",
  "form-action 'self'",
  `frame-ancestors ${frameAncestors}`,
].join("; ");

const config: NextConfig = {
  // Self-contained server for the Docker image
  output: process.env.NEXT_STANDALONE === "true" ? "standalone" : undefined,
  outputFileTracingRoot: import.meta.dirname,
  turbopack: { root: import.meta.dirname },
  poweredByHeader: false,
  reactStrictMode: true,
  headers: async () => [
    {
      source: "/:path*",
      headers: [
        { key: "Content-Security-Policy", value: contentSecurityPolicy("'none'") },
        { key: "X-Content-Type-Options", value: "nosniff" },
        // Invite links carry a token.
        { key: "Referrer-Policy", value: "no-referrer" },
        { key: "Permissions-Policy", value: "camera=(), microphone=(), geolocation=()" },
      ],
    },
    {
      // Hospitals show it on their own websites. It uses no cookie or login, so framing it gains nothing.
      source: "/chat/:hospital",
      headers: [{ key: "Content-Security-Policy", value: contentSecurityPolicy("https: http://localhost:*") }],
    },
  ],
};

export default config;
