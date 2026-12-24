import { defineConfig, devices } from "@playwright/test";

const url = "http://localhost:3100";

/** The backend is simulated in the browser (e2e/fake-backend.ts). Needs `npm run build` first. */
export default defineConfig({
  testDir: "e2e",
  fullyParallel: true,
  forbidOnly: Boolean(process.env.CI),
  retries: process.env.CI ? 1 : 0,
  workers: 2,
  timeout: 20_000,
  use: { baseURL: url, actionTimeout: 5_000, trace: "retain-on-failure", timezoneId: "America/New_York" },
  projects: [
    { name: "chromium", use: { ...devices["Desktop Chrome"] }, testIgnore: /patient-(login|app)/ },
    // Patients' phones: their screen size, touch and user agent. Both in Chromium, the browser CI installs,
    // so the iPhone's WebKit itself is not tested.
    { name: "iphone-se", use: { ...devices["iPhone SE"], browserName: "chromium" }, testMatch: /patient-(login|app)/ },
    { name: "pixel-7", use: { ...devices["Pixel 7"] }, testMatch: /patient-(login|app)/ },
  ],
  webServer: [
    { command: "npm run start -- --port 3100", url, reuseExistingServer: false, env: { NIVA_VOICE_ENABLED: "false" } },
    // The same build with the voice option on, see e2e/voice.spec.ts.
    { command: "npm run start -- --port 3101", url: "http://localhost:3101", reuseExistingServer: false, env: { NIVA_VOICE_ENABLED: "true", NIVA_LIVEKIT_URL: "ws://127.0.0.1:9" } },
  ],
});
