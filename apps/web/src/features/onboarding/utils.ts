import type { Checklist, Option, StepStatus } from "@marunthagam/api-client";
import { formatDateLong, type SelectOption } from "@marunthagam/ui";
import type { IconName } from "@marunthagam/ui";

export { applyGstin, companyFormFrom, gstStatusTone, type GstStatusTone } from "@marunthagam/validation";

/** Screen copy per step code (the API sends codes, routes and status; words are the UI's job). */
export const STEP_COPY: Record<string, { title: string; description: string; icon: IconName }> = {
  BUSINESS: { title: "Business profile", description: "What kind of pharmacy you run.", icon: "store" },
  COMPANY: { title: "Company & GST", description: "GSTIN, legal name and address.", icon: "building" },
  LICENCES: { title: "Licences & pharmacist", description: "Drug licences and the pharmacist in charge.", icon: "licence" },
  BRANCHES: { title: "Branches", description: "Your shops and their addresses.", icon: "warehouse" },
  BOOKS: { title: "Books", description: "Financial year and books start date.", icon: "books" },
  CONFIGURATION: { title: "Billing preferences", description: "Stock rules, rounding and bill paper.", icon: "settings" },
  TEAM: { title: "Team", description: "Invite staff with roles.", icon: "users" },
  DATA: { title: "Data import", description: "Start fresh, Excel, or move from old software.", icon: "database" },
  DEVICES: { title: "Devices & printers", description: "Desktop app, printers and scanners.", icon: "printer" },
  PLAN: { title: "Plan", description: "Choose a plan or enter a license key.", icon: "credit-card" },
  PRACTICE: { title: "Practice", description: "Try a bill with sample data.", icon: "scan" },
};

export const stepCopy = (code: string | undefined) =>
  STEP_COPY[code ?? ""] ?? { title: code ?? "", description: "", icon: "circle" as IconName };

export const withSlash = (path: string) => (path.endsWith("/") ? path : `${path}/`);

/** The step after `code` that can be worked on now; go-live when none is left. */
export function nextRoute(checklist: Checklist | undefined, code: string): string {
  const steps = checklist?.steps ?? [];
  const i = steps.findIndex((s) => s.code === code);
  const next = steps.slice(i + 1).find((s) => s.available && s.status === "TODO") ?? steps.find((s) => s.available && s.status === "TODO" && s.code !== code);
  return next?.route ? withSlash(next.route) : "/onboarding/go-live/";
}

export function previousRoute(checklist: Checklist | undefined, code: string): string {
  const steps = checklist?.steps ?? [];
  const i = steps.findIndex((s) => s.code === code);
  const prev = steps.slice(0, Math.max(0, i)).reverse().find((s) => s.available);
  return prev?.route ? withSlash(prev.route) : "/onboarding/";
}

export function progress(checklist: Checklist | undefined) {
  const required = (checklist?.steps ?? []).filter((s) => s.required && s.available);
  const done = required.filter((s) => s.status === "DONE").length;
  return { done, total: required.length };
}

export type StepState = "done" | "skipped" | "todo" | "later";
export function stepState(s: StepStatus): StepState {
  if (!s.available || s.status === "NOT_AVAILABLE") return "later";
  if (s.status === "DONE") return "done";
  if (s.status === "SKIPPED") return "skipped";
  return "todo";
}

export const toSelect = (options: readonly Option[] | undefined): SelectOption[] =>
  (options ?? []).map((o) => ({ value: o.code ?? "", label: o.label ?? o.code ?? "" }));

/** "1 April 2026 to 31 March 2027": a wrong FY is the most common set-up mistake, so the dates are said in words. */
export function fyInWords(start: string, end: string): string {
  return `${formatDateLong(start)} to ${formatDateLong(end)}`;
}

/** Today in the browser's time zone as yyyy-MM-dd (dates are rendered client-side only). */
export function todayIso(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
}

const limit = (n: number | null | undefined, unit: string) => (n == null ? `Unlimited ${unit}` : `${n} ${unit}`);

/** One line of what a plan allows (PLT-14); a missing limit means unlimited. */
export function planSummary(p: { maxUsers?: number | null; maxBranches?: number | null; maxInvoicesPerMonth?: number | null }) {
  return [limit(p.maxUsers, "users"), limit(p.maxBranches, "branches"), limit(p.maxInvoicesPerMonth, "invoices a month")].join(" · ");
}
