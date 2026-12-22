import { defineConfig } from "vitest/config";

export default defineConfig({
  resolve: { alias: { "@": new URL("./src", import.meta.url).pathname.replace(/^\/([A-Za-z]:)/, "$1") } },
  test: { environment: "jsdom", include: ["tests/**/*.test.{ts,tsx}"], globals: true, restoreMocks: true, unstubGlobals: true },
});
