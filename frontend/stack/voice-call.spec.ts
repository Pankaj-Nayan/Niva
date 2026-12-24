import { execSync } from "node:child_process";

import { expect, test } from "@playwright/test";

const BACKEND_LOG = process.env.BACKEND_LOG_COMMAND ?? "docker compose -f ../infrastructure/docker-compose.yml --profile app logs --since 10m backend";

/** The development SMS sender writes text messages to the backend's log. */
async function smsCode(phone: string): Promise<string> {
  for (let attempt = 0; attempt < 15; attempt++) {
    const log = execSync(BACKEND_LOG, { encoding: "utf8", maxBuffer: 64 * 1024 * 1024, stdio: ["ignore", "pipe", "pipe"] });
    const code = [...log.matchAll(new RegExp(`\\[dev SMS\\] to \\${phone}: .*?\\b(\\d{6})\\b`, "g"))].at(-1)?.[1];
    if (code) return code;
    await new Promise((resolve) => setTimeout(resolve, 1000));
  }
  throw new Error(`No verification code for ${phone} in the backend's log`);
}

test("a patient's browser on this machine connects a call in mock mode", async ({ page }) => {
  // The connections the page makes, to read which addresses LiveKit offered.
  await page.addInitScript(() => {
    const Native = window.RTCPeerConnection;
    const made: RTCPeerConnection[] = [];
    Object.assign(window, { nivaConnections: made });
    window.RTCPeerConnection = class extends Native {
      constructor(...args: ConstructorParameters<typeof RTCPeerConnection>) {
        super(...args);
        made.push(this);
      }
    };
  });
  await page.goto("/care/demo/talk");
  const digits = `9${String(Math.floor(Math.random() * 1e9)).padStart(9, "0")}`;
  await page.getByLabel("Mobile number").fill(digits);
  await page.getByRole("button", { name: "Send code" }).click();
  await page.getByLabel("6-digit code").fill(await smsCode(`+91${digits}`));
  await page.getByRole("button", { name: "Continue" }).click();
  await page.getByRole("button", { name: "I agree" }).click();

  await page.getByRole("button", { name: "Talk on a call" }).click();
  // The voice agent says what it does over the call's data channel: this needs the media connection.
  await expect(page.getByText(/Listening\. Speak now\.|One moment…|The assistant is speaking/).first()).toBeVisible({ timeout: 30_000 });
  await expect(page.getByText("The call could not be connected")).toHaveCount(0);

  // On Docker Desktop (Windows, macOS) the browser can't reach the container's address; LiveKit must also offer
  // 127.0.0.1, which the published ports lead to. On Linux the container's address works too, so check the offer.
  const offered = await page.evaluate(async () => {
    const addresses: string[] = [];
    for (const connection of (window as unknown as { nivaConnections: RTCPeerConnection[] }).nivaConnections) {
      (await connection.getStats()).forEach((report: { type: string; address?: string; port?: number; protocol?: string }) => {
        if (report.type === "remote-candidate") addresses.push(`${report.protocol} ${report.address}:${report.port}`);
      });
    }
    return addresses;
  });
  expect(offered, "LiveKit offers this machine's loopback address").toContainEqual(expect.stringContaining("127.0.0.1:"));

  await page.getByRole("button", { name: "Hang up" }).click();
  await expect(page.getByText("The call has ended")).toBeVisible();
});
