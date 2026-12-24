import { describe, expect, it } from "vitest";

import { formatWait } from "@/features/response-times";

describe("formatWait", () => {
  it("reads as people say it", () => {
    expect(formatWait(null)).toBe("No answers yet");
    expect(formatWait(12)).toBe("Under a minute");
    expect(formatWait(4 * 60 + 20)).toBe("4 min");
    expect(formatWait(3600)).toBe("1 h");
    expect(formatWait(65 * 60)).toBe("1 h 5 min");
  });
});
