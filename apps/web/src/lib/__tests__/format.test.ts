import { describe, expect, it } from "vitest";
import {
  formatCurrencyAmount,
  formatDuration,
  formatInOrgTimezone,
} from "../format";

describe("format utilities", () => {
  it("formats call durations in MM:SS", () => {
    expect(formatDuration(null)).toBe("—");
    expect(formatDuration(0)).toBe("00:00");
    expect(formatDuration(125)).toBe("02:05");
  });

  it("renders UTC timestamps in organization timezone and formats currency", () => {
    const rendered = formatInOrgTimezone("2026-12-09T09:00:00Z", "Asia/Kolkata");
    expect(rendered).toContain("09 Dec 2026");
    expect(formatInOrgTimezone(null, "Asia/Kolkata")).toBe("—");
    expect(formatCurrencyAmount(120000.5, "INR")).toContain("1,20,000.5");
  });
});
