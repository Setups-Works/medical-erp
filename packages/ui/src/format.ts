import { format, parseISO } from "date-fns";

/** 21 Nov 2026 (DESIGN_LANGUAGE §8). Accepts yyyy-MM-dd or an ISO timestamp. */
export function formatDate(value: string | null | undefined): string {
  if (!value) return "";
  return format(parseISO(value), "dd MMM yyyy");
}

/** "FY 2026-27" from the FY start date (yyyy-MM-dd). The dates themselves come from the API. */
export function formatFinancialYear(startDate: string, endDate: string): string {
  const start = parseISO(startDate).getFullYear();
  const end = parseISO(endDate).getFullYear();
  return `FY ${start}-${String(end).slice(-2)}`;
}

/**
 * ₹1,23,456.50 from an API money string ("123456.5000"). Works on the string so no float ever touches money
 * (AGENTS.md rule 5). Rounds half-up to 2 dp for display only.
 */
export function formatMoney(amount: string | null | undefined): string {
  if (amount === null || amount === undefined || amount === "") return "";
  const m = /^(-?)(\d+)(?:\.(\d+))?$/.exec(amount.trim());
  if (!m) return amount;
  const [, sign, intPart = "0", frac = ""] = m;
  let cents = (frac + "000").slice(0, 3);
  let whole = intPart.replace(/^0+(?=\d)/, "");
  // half-up on the third decimal
  let two = Number.parseInt(cents.slice(0, 2), 10);
  if (Number.parseInt(cents[2]!, 10) >= 5) {
    two += 1;
    if (two === 100) {
      two = 0;
      whole = addOne(whole);
    }
  }
  cents = String(two).padStart(2, "0");
  const grouped = groupIndian(whole);
  const negative = sign === "-" && (whole !== "0" || cents !== "00");
  return `${negative ? "−" : ""}₹${grouped}.${cents}`;
}

/** A 4-dp quantity string without trailing zeros: "120.0000" -> "120", "12.5000" -> "12.5", "-3.0000" -> "-3". String work only. */
export function formatQty(qty: string | null | undefined): string {
  if (qty === null || qty === undefined || qty.trim() === "") return "";
  const m = /^(-?)(\d+)(?:\.(\d+))?$/.exec(qty.trim());
  if (!m) return qty;
  const [, sign, whole = "0", frac = ""] = m;
  const trimmed = frac.replace(/0+$/, "");
  const intPart = whole.replace(/^0+(?=\d)/, "");
  const grouped = intPart.length > 3 ? intPart.slice(0, -3).replace(/\B(?=(\d{2})+(?!\d))/g, ",") + "," + intPart.slice(-3) : intPart;
  const isZero = intPart === "0" && trimmed === "";
  return `${sign && !isZero ? "−" : ""}${grouped}${trimmed ? `.${trimmed}` : ""}`;
}

/** A count with Indian digit grouping (1,54,823). Whole numbers only: counts of rows, items, people. */
export function formatCount(n: number | null | undefined): string {
  const v = Math.trunc(n ?? 0);
  const sign = v < 0 ? "−" : "";
  return sign + groupIndian(String(Math.abs(v)));
}

/** 12_400_000 → "11.8 MB" (1024-based, one decimal). Display only. */
export function formatFileSize(bytes: number | null | undefined): string {
  const b = bytes ?? 0;
  if (b < 1024) return `${b} B`;
  if (b < 1024 * 1024) return `${(b / 1024).toFixed(1)} KB`;
  return `${(b / (1024 * 1024)).toFixed(1)} MB`;
}

/** "1 April 2026": dates said in words where a mistake is costly (financial year, go-live). Accepts yyyy-MM-dd. */
export function formatDateLong(value: string | null | undefined): string {
  if (!value) return "";
  return format(parseISO(value), "d MMMM yyyy");
}

/** "Tuesday, 24 November": the day at the top of a dashboard. Accepts yyyy-MM-dd. */
export function formatDayLong(value: string | null | undefined): string {
  if (!value) return "";
  return format(parseISO(value), "EEEE, d MMMM");
}

/** Short weekday of an ISO date, e.g. "Tue". For chart labels. */
export function formatWeekday(value: string): string {
  return format(parseISO(value), "EEE");
}

/** Today as yyyy-MM-dd in a given IANA time zone (e.g. the tenant's), whatever the browser's zone is. */
export function isoDateInZone(timeZone: string, now: Date = new Date()): string {
  return new Intl.DateTimeFormat("en-CA", { timeZone, year: "numeric", month: "2-digit", day: "2-digit" }).format(now);
}

/** "18 Dec 2026, 6:42 pm": an instant said in a given IANA time zone (the business's), whatever the browser's zone is. */
export function formatInstantInZone(iso: string | null | undefined, timeZone: string): string {
  if (!iso) return "";
  return new Intl.DateTimeFormat("en-IN", { timeZone, day: "numeric", month: "short", year: "numeric", hour: "numeric", minute: "2-digit", hour12: true })
    .format(new Date(iso))
    .replace(/\bam\b/i, "am")
    .replace(/\bpm\b/i, "pm");
}

/** "9:12 am": only the time of an instant, in a given IANA time zone. */
export function formatTimeInZone(iso: string | null | undefined, timeZone: string): string {
  if (!iso) return "";
  return new Intl.DateTimeFormat("en-IN", { timeZone, hour: "numeric", minute: "2-digit", hour12: true }).format(new Date(iso)).toLowerCase();
}

/** The offset of a zone from UTC at an instant, in minutes (no daylight saving needed: the zone's own rules are used). */
function zoneOffsetMinutes(timeZone: string, at: Date): number {
  const p = Object.fromEntries(
    new Intl.DateTimeFormat("en-CA", { timeZone, hourCycle: "h23", year: "numeric", month: "2-digit", day: "2-digit", hour: "2-digit", minute: "2-digit", second: "2-digit" })
      .formatToParts(at)
      .map((x) => [x.type, x.value]),
  );
  const asUtc = Date.UTC(Number(p.year), Number(p.month) - 1, Number(p.day), Number(p.hour), Number(p.minute), Number(p.second));
  return Math.round((asUtc - at.getTime()) / 60000);
}

/** A wall-clock date (yyyy-MM-dd) and time (HH:mm) said in a zone, as the UTC instant they mean ("" if either is missing). */
export function instantFromZone(date: string, time: string, timeZone: string): string {
  if (!date || !time) return "";
  const [y, mo, d] = date.split("-").map(Number);
  const [h, mi] = time.split(":").map(Number);
  const guess = Date.UTC(y!, mo! - 1, d!, h!, mi!);
  return new Date(guess - zoneOffsetMinutes(timeZone, new Date(guess)) * 60000).toISOString();
}

/** The date (yyyy-MM-dd) and time (HH:mm) an instant is on the wall clock of a zone: the inverse of instantFromZone. */
export function zonedParts(iso: string | null | undefined, timeZone: string): { date: string; time: string } {
  if (!iso) return { date: "", time: "" };
  const at = new Date(iso);
  const time = new Intl.DateTimeFormat("en-GB", { timeZone, hourCycle: "h23", hour: "2-digit", minute: "2-digit" }).format(at);
  return { date: isoDateInZone(timeZone, at), time };
}

function addOne(digits: string): string {
  const arr = digits.split("");
  let i = arr.length - 1;
  while (i >= 0) {
    if (arr[i] === "9") {
      arr[i] = "0";
      i -= 1;
    } else {
      arr[i] = String(Number.parseInt(arr[i]!, 10) + 1);
      return arr.join("");
    }
  }
  return "1" + arr.join("");
}

/** en-IN grouping: last three digits, then pairs (1,23,45,678). */
function groupIndian(digits: string): string {
  if (digits.length <= 3) return digits;
  const last3 = digits.slice(-3);
  let rest = digits.slice(0, -3);
  const parts: string[] = [];
  while (rest.length > 2) {
    parts.unshift(rest.slice(-2));
    rest = rest.slice(0, -2);
  }
  if (rest) parts.unshift(rest);
  return `${parts.join(",")},${last3}`;
}

/** "₹32.28" hint for the reference's MRP (display only; the real MRP is entered per batch at purchase). */
export function mrpHint(mrp: number | string | undefined): string | null {
  if (mrp === undefined || mrp === "") return null;
  const text = String(mrp);
  return Number(text) > 0 ? formatMoney(text) : null;
}
