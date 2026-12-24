import { defineConfig, devices } from "@playwright/test";

/**
 * Against a running stack (docker compose --profile app, with NIVA_VOICE_ENABLED=true), not the fake backend:
 *   npx playwright test -c playwright.stack.config.ts
 * Reads the development SMS code from the backend's log, so Docker must be reachable.
 */
export default defineConfig({
  testDir: "stack",
  timeout: 90_000,
  workers: 1,
  use: {
    ...devices["Desktop Chrome"],
    baseURL: process.env.WEB_URL ?? "http://localhost:3000",
    trace: "retain-on-failure",
    // A fake microphone, allowed when the page asks, as a patient would allow it. Not granted beforehand:
    // that would make Chrome reveal this machine's addresses and hide the problem this checks.
    launchOptions: { args: ["--use-fake-ui-for-media-stream", "--use-fake-device-for-media-stream"] },
  },
});
