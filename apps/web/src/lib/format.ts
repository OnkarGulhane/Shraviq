export function formatDuration(seconds: number | null | undefined): string {
  if (seconds === null || seconds === undefined) return "—";
  const mins = Math.floor(seconds / 60);
  const secs = seconds % 60;
  return `${String(mins).padStart(2, "0")}:${String(secs).padStart(2, "0")}`;
}

export function formatInOrgTimezone(iso: string | null | undefined, timezone: string): string {
  if (!iso) return "—";
  try {
    return new Intl.DateTimeFormat("en-IN", {
      timeZone: timezone,
      year: "numeric",
      month: "short",
      day: "2-digit",
      hour: "2-digit",
      minute: "2-digit",
      second: "2-digit",
    }).format(new Date(iso));
  } catch {
    return new Date(iso).toLocaleString();
  }
}

export function formatCurrencyAmount(amount: number, currency: string): string {
  try {
    return new Intl.NumberFormat("en-IN", {
      style: "currency",
      currency: currency || "INR",
      maximumFractionDigits: 2,
    }).format(amount);
  } catch {
    return `${currency || "INR"} ${amount.toFixed(2)}`;
  }
}

export function formatStorageBytes(bytes: number | null | undefined): string {
  if (bytes == null || !Number.isFinite(bytes) || bytes < 0) return "—";
  if (bytes < 1024) return `${Math.round(bytes)} B`;
  const kb = bytes / 1024;
  if (kb < 1024) return `${kb.toFixed(1)} KB`;
  const mb = kb / 1024;
  if (mb < 1024) return `${mb.toFixed(1)} MB`;
  const gb = mb / 1024;
  return `${gb.toFixed(2)} GB`;
}

function getOrgDateParts(
  date: Date,
  timeZone: string,
): { year: number; month: number; day: number; hour: number; minute: number; second: number } | null {
  try {
    const formatter = new Intl.DateTimeFormat("en-US", {
      timeZone: timeZone || "Asia/Kolkata",
      year: "numeric",
      month: "2-digit",
      day: "2-digit",
      hour: "2-digit",
      minute: "2-digit",
      second: "2-digit",
      hourCycle: "h23",
    });
    const parts = formatter.formatToParts(date);
    const getNum = (type: Intl.DateTimeFormatPartTypes) => {
      const value = parts.find((p) => p.type === type)?.value;
      return value ? Number.parseInt(value, 10) : NaN;
    };
    const year = getNum("year");
    const month = getNum("month");
    const day = getNum("day");
    const hour = getNum("hour") % 24;
    const minute = getNum("minute");
    const second = getNum("second");
    if ([year, month, day, hour, minute, second].some((v) => Number.isNaN(v))) {
      return null;
    }
    return { year, month, day, hour, minute, second };
  } catch {
    return null;
  }
}

function getTimeZoneOffsetMs(utcMs: number, timeZone: string): number {
  const parts = getOrgDateParts(new Date(utcMs), timeZone);
  if (!parts) return 0;
  const asUtc = Date.UTC(
    parts.year,
    parts.month - 1,
    parts.day,
    parts.hour,
    parts.minute,
    parts.second,
  );
  const roundedUtcSec = Math.floor(utcMs / 1000) * 1000;
  return asUtc - roundedUtcSec;
}

export function orgLocalDateTimeToUtcIso(
  localDateTimeStr: string,
  timeZone = "Asia/Kolkata",
): string {
  const match = localDateTimeStr
    .trim()
    .match(/^(\d{4})-(\d{2})-(\d{2})(?:T|\s)(\d{2}):(\d{2})(?::(\d{2}))?(?:\.(\d{1,3}))?$/);
  if (!match) {
    const parsed = new Date(localDateTimeStr);
    return Number.isNaN(parsed.getTime()) ? "" : parsed.toISOString();
  }
  const [, y, m, d, h, min, sec = "0", ms = "0"] = match;
  const utcGuess = Date.UTC(
    Number(y),
    Number(m) - 1,
    Number(d),
    Number(h),
    Number(min),
    Number(sec),
    Number(ms.padEnd(3, "0")),
  );
  const offset1 = getTimeZoneOffsetMs(utcGuess, timeZone);
  const candidate = utcGuess - offset1;
  const offset2 = getTimeZoneOffsetMs(candidate, timeZone);
  return new Date(utcGuess - offset2).toISOString();
}

export function orgDateRangeBoundaryToUtcIso(
  dateYmd: string,
  boundary: "start" | "end",
  timeZone = "Asia/Kolkata",
): string {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(dateYmd)) return "";
  return boundary === "start"
    ? orgLocalDateTimeToUtcIso(`${dateYmd}T00:00:00.000`, timeZone)
    : orgLocalDateTimeToUtcIso(`${dateYmd}T23:59:59.999`, timeZone);
}

export function utcIsoToOrgDateTimeLocalInput(
  isoUtc: string | null | undefined,
  timeZone = "Asia/Kolkata",
): string {
  if (!isoUtc) return "";
  const date = new Date(isoUtc);
  if (Number.isNaN(date.getTime())) return "";
  const parts = getOrgDateParts(date, timeZone);
  if (!parts) return "";
  const pad = (n: number) => String(n).padStart(2, "0");
  return `${parts.year}-${pad(parts.month)}-${pad(parts.day)}T${pad(parts.hour)}:${pad(parts.minute)}`;
}

export function utcIsoToOrgDateInput(
  isoUtc: string | null | undefined,
  timeZone = "Asia/Kolkata",
): string {
  if (!isoUtc) return "";
  const date = new Date(isoUtc);
  if (Number.isNaN(date.getTime())) return "";
  const parts = getOrgDateParts(date, timeZone);
  if (!parts) return "";
  const pad = (n: number) => String(n).padStart(2, "0");
  return `${parts.year}-${pad(parts.month)}-${pad(parts.day)}`;
}

export function getOrgTodayYmd(timeZone = "Asia/Kolkata"): string {
  return utcIsoToOrgDateInput(new Date().toISOString(), timeZone);
}

export function addDaysYmd(ymd: string, deltaDays: number): string {
  const match = ymd.match(/^(\d{4})-(\d{2})-(\d{2})$/);
  if (!match) return ymd;
  const d = new Date(Date.UTC(Number(match[1]), Number(match[2]) - 1, Number(match[3]) + deltaDays));
  const pad = (n: number) => String(n).padStart(2, "0");
  return `${d.getUTCFullYear()}-${pad(d.getUTCMonth() + 1)}-${pad(d.getUTCDate())}`;
}

