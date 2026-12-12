import { describe, expect, it } from "vitest";
import {
  addDaysYmd,
  formatCurrencyAmount,
  formatDuration,
  formatInOrgTimezone,
  formatStorageBytes,
  orgDateRangeBoundaryToUtcIso,
  orgLocalDateTimeToUtcIso,
  utcIsoToOrgDateInput,
  utcIsoToOrgDateTimeLocalInput,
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

  it("formats storage bytes across KB, MB, and GB boundaries", () => {
    expect(formatStorageBytes(512)).toBe("512 B");
    expect(formatStorageBytes(2048)).toBe("2.0 KB");
    expect(formatStorageBytes(10 * 1024 * 1024)).toBe("10.0 MB");
    expect(formatStorageBytes(25 * 1024 * 1024 * 1024)).toBe("25.00 GB");
  });

  it("converts between UTC ISO and organization timezone wall-clock dates cleanly", () => {
    // 2026-12-09T00:00:00+05:30 is 2026-12-08T18:30:00.000Z
    expect(orgDateRangeBoundaryToUtcIso("2026-12-09", "start", "Asia/Kolkata")).toBe(
      "2026-12-08T18:30:00.000Z",
    );
    expect(orgDateRangeBoundaryToUtcIso("2026-12-09", "end", "Asia/Kolkata")).toBe(
      "2026-12-09T18:29:59.999Z",
    );
    expect(orgLocalDateTimeToUtcIso("2026-12-09T14:30", "Asia/Kolkata")).toBe(
      "2026-12-09T09:00:00.000Z",
    );
    expect(utcIsoToOrgDateTimeLocalInput("2026-12-09T09:00:00Z", "Asia/Kolkata")).toBe(
      "2026-12-09T14:30",
    );
    expect(utcIsoToOrgDateInput("2026-12-08T19:00:00Z", "Asia/Kolkata")).toBe("2026-12-09");
    expect(addDaysYmd("2026-12-09", -6)).toBe("2026-12-03");
  });
});
