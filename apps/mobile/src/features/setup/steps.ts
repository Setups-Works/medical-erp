import type { Checklist } from "@marunthagam/api-client";
import type { IconName } from "@/ui";

/** The server's step codes, and two of our own: the account before them, and going live after them. */
export const PAGES = ["ACCOUNT", "BUSINESS", "COMPANY", "LICENCES", "BRANCHES", "BOOKS", "CONFIGURATION", "DATA", "GO_LIVE"] as const;
export type Page = (typeof PAGES)[number];

/** The six steps a person counts. Some have more than one page, so that no page gets long. */
export const STEPS: readonly { title: string; icon: IconName; pages: readonly Page[] }[] = [
  { title: "Your account", icon: "user", pages: ["ACCOUNT"] },
  { title: "Company and GSTIN", icon: "building", pages: ["BUSINESS", "COMPANY"] },
  { title: "Drug licence", icon: "licence", pages: ["LICENCES"] },
  { title: "Branch and bill numbers", icon: "store", pages: ["BRANCHES", "BOOKS", "CONFIGURATION"] },
  { title: "First medicines", icon: "pill", pages: ["DATA"] },
  { title: "Go live", icon: "rocket", pages: ["GO_LIVE"] },
];

/** The name of a page where the server's check names it. */
export const PAGE_WORDS: Partial<Record<Page, string>> = {
  BUSINESS: "Business profile",
  COMPANY: "Company & GST",
  LICENCES: "Licences & pharmacist",
  BRANCHES: "Branches",
  BOOKS: "Books",
  CONFIGURATION: "Billing preferences",
};

const settled = (page: Page, checklist: Checklist) => {
  const step = checklist.steps?.find((s) => s.code === page);
  return !step || !step.available || step.status === "DONE" || step.status === "SKIPPED";
};
/** Confirming the account can wait and going live is the end, so neither holds anyone up. */
const open = (page: Page, checklist: Checklist) => page !== "ACCOUNT" && page !== "GO_LIVE" && !settled(page, checklist);

export const stepOf = (page: Page) => STEPS.findIndex((s) => s.pages.includes(page));
/** How many of a step's pages are saved decides where it stands. The account counts as done once the person is past it. */
export const stepDone = (i: number, checklist: Checklist) => STEPS[i]!.pages.every((p) => p !== "GO_LIVE" && !open(p, checklist));

/** Where to start: the account for a new shop, else the first page that is not saved yet. */
export function firstPage(checklist: Checklist): Page {
  if (open("BUSINESS", checklist)) return "ACCOUNT";
  return PAGES.find((p) => open(p, checklist)) ?? "GO_LIVE";
}

/** After saving `page`: the next one still to do, then one left behind, then go live. */
export function nextPage(page: Page, checklist: Checklist): Page {
  const after = PAGES.slice(PAGES.indexOf(page) + 1);
  return after.find((p) => open(p, checklist)) ?? PAGES.find((p) => p !== page && open(p, checklist)) ?? "GO_LIVE";
}
export const pageBefore = (page: Page): Page | undefined => PAGES[PAGES.indexOf(page) - 1];

/** The page that puts a failed go-live check right. */
export function fixOf(code: string | undefined): Page | undefined {
  if (code === "LICENCES_VALID") return "LICENCES";
  if (code === "INVOICE_SERIES") return "BOOKS"; // Numbers are made for the year of the books, so a past year leaves today without.
  if (code === "OWNER_EMAIL_VERIFIED") return "ACCOUNT";
  return PAGES.find((p) => code === `STEP_${p}`);
}

/** "/home", or this screen right after Create a new shop. */
let start: "/home" | "/setup" = "/home";
export const startPage = () => start;
export const startWith = (page: "/home" | "/setup") => void (start = page);
