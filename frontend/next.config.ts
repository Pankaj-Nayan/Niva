import type { NextConfig } from "next";

const config: NextConfig = {
  // Self-contained server for the Docker image
  output: process.env.NEXT_STANDALONE === "true" ? "standalone" : undefined,
  outputFileTracingRoot: import.meta.dirname,
  turbopack: { root: import.meta.dirname },
  poweredByHeader: false,
  reactStrictMode: true,
  // Hospitals have given out the former addresses.
  redirects: async () => [
    { source: "/patient", destination: "/care", permanent: false },
    { source: "/patient/:hospital", destination: "/care/:hospital", permanent: false },
  ],
  headers: async () => [
    {
      source: "/:path*",
      headers: [
        // The content security and permissions policies differ per response, see src/proxy.ts.
        { key: "Strict-Transport-Security", value: "max-age=31536000; includeSubDomains" }, // ignored over HTTP
        { key: "X-Content-Type-Options", value: "nosniff" },
        // Invite links carry a token.
        { key: "Referrer-Policy", value: "no-referrer" },
      ],
    },
  ],
};

export default config;
