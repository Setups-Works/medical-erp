import plan from "../generated/mobile.json";
import { AUTONOMY, PREFLIGHT, RULES } from "./phase-gate";
import type { PageRow } from "./ship";

/**
 * The mobile app plan (docs/mobile/screens.json, copied here by scripts/mobile/build-plan.mjs) and its prompts. The Hub
 * screen, `npm run agent-task -- mobile` and the prompts all read this one list, so they cannot disagree. Pure: no
 * database, no React.
 */

export type MobileStage = { key: string; name: string; goal: string; exit: string };
export type MobileMenu = { key: string; name: string; tabs: string[]; shows: string; picture: string };
export type MobileFoundation = { id: string; title: string; why: string; build: string[]; done: string[]; needs: string[] };
export type MobileScreen = {
  key: string;
  name: string;
  route: string;
  stage: string;
  features: string[];
  featureText: string;
  edition: string;
  roles: string;
  menus: string[];
  what: string;
  shows: string[];
  does: string[];
  web: string;
  api: string[];
  permissions: string[];
  offline: string;
  notOnPhone: string;
  pictures?: string[];
};
export type MobilePlan = { phase: string; section: string; stages: MobileStage[]; menus: MobileMenu[]; foundation: MobileFoundation[]; screens: MobileScreen[] };

export const MOBILE = plan as MobilePlan;
export const isMobileRoute = (route: string) => route.startsWith("mobile:/");
export const mobileScreen = (route: string) => MOBILE.screens.find((s) => s.route === route);
/** The seed turns each foundation line of PHASE_PLAN.md into a card whose title starts with its id. */
export const isFoundationCard = (title: string, id: string) => title.startsWith(`${id} `);

export const MOBILE_READ = [
  "AGENTS.md (root)",
  "apps/mobile/AGENTS.md",
  "docs/decisions/0036-one-mobile-app-for-every-role.md",
  "docs/mobile/MOBILE_APP_PLAN.md",
  "docs/mobile/FOUNDATION.md",
  "docs/mobile/BUILD_A_SCREEN.md",
];
export const MOBILE_VERIFY = "pnpm --filter mobile typecheck && pnpm --filter mobile test && pnpm check:design && pnpm check:hardcode && pnpm check:api && node scripts/mobile/build-plan.mjs --check";

const bullets = (xs: string[]) => xs.map((x) => `- ${x}`).join("\n");

const MOBILE_RULES = [
  "MOBILE RULES (where an earlier or later line speaks of the web app, apps/web, 1280 px, Playwright or keyboard, these replace it for apps/mobile):",
  "- One app for every role. A screen opens by permission and edition, never by role name. The server checks again on every call.",
  "- The server prices, taxes and numbers every document. The phone never works out money on its own, except the offline bill, which uses packages/billing-engine and the shared test vectors.",
  "- Reuse the existing endpoints through packages/api-client. Add an endpoint only when none fits, in the module that owns it, with a cross-tenant test and the regenerated OpenAPI.",
  "- Parts come from apps/mobile/src/ui and the generated tokens. No colour value, no second button, no web component in the app.",
  "- The screen opens in Expo Go. Bluetooth, encrypted storage and push load behind an interface with a fallback, and are tested in the development build.",
  "- Every write sends an Idempotency-Key. Anything kept for later goes through the outbox with an id made on the phone.",
  "- Tokens stay in the phone's secure store. No patient or prescription detail in logs, pushes, caches or screenshots.",
  `- Checks for the app: ${MOBILE_VERIFY}. Backend touched: also ./mvnw verify in backend/marunthagam-api.`,
].join("\n");

export const MOBILE_BAR = [
  "COMPLETE MEANS ALL OF THIS:",
  "- Everything under Shows and Does works on the real API: loading, empty, error, no permission and no connection included.",
  "- It matches the mock-up in Hub → Mobile app, in light and dark, on a small (360 wide) and a large phone, with large text.",
  "- Touch targets are 44 points or more; every control has a name for the screen reader.",
  "- Same rules and messages as the web screen (packages/validation), and the same totals for the same data.",
  "- A unit test for each rule, a component test for the screen, and one Maestro flow. None skipped.",
  "- apps/mobile/AGENTS.md and docs/planning/CURRENT_STATE.md say what now exists.",
].join("\n");

/** Prompt for one foundation task. `card` is its Hub card number once the plan has been imported. */
export function foundationPrompt(f: MobileFoundation, card?: number | null): string {
  const n = card ? String(card) : "<card#>";
  return [
    PREFLIGHT,
    `Build ONE part of the Marunthagam mobile foundation: ${f.id} · ${f.title}. ${f.why}`,
    f.needs.length ? `It needs ${f.needs.join(", ")} merged first. If one is not merged, build that one first.` : "It needs nothing before it.",
    `Read in this order: ${MOBILE_READ.join(" · ")}. FOUNDATION.md has the section for ${f.id}.`,
    `1. cd project-management && npm run agent-task -- mobile ${f.id}   (brief and card number), then npm run agent-task -- start ${n}. Branch feature/${n}-${f.id.toLowerCase()} from origin/develop.`,
    "2. Build:",
    bullets(f.build),
    "3. Done when:",
    bullets(f.done),
    `4. One PR into develop with the line "Hub tasks: #${n}", then npm run agent-task -- review ${n} "what changed · PR link · how verified".`,
    "Anything that needs a real phone, a store account or a signing key and that you cannot do here: say so in the PR as not checked. Never claim it.",
    MOBILE_RULES,
    RULES,
    AUTONOMY,
  ].join("\n");
}

/** Prompt for one screen: the same life as a web page (start-page → PR → finish-page → merge). */
export function screenPrompt(s: MobileScreen, held = ""): string {
  const stage = MOBILE.stages.find((x) => x.key === s.stage);
  return [
    PREFLIGHT,
    `Build the Marunthagam mobile screen "${s.name}" (${s.route}), stage ${s.stage} ${stage?.name ?? ""}, feature ${s.features.join(", ")}.${held}`,
    s.what,
    `The foundation (${MOBILE.foundation[0].id} to ${MOBILE.foundation[MOBILE.foundation.length - 1].id}) comes first: npm run agent-task -- mobile shows what is merged. If a part this screen needs is missing, build that part first.`,
    `Read in this order: ${MOBILE_READ.join(" · ")}, then the screen's section in docs/mobile/SCREENS.md.`,
    "Shows:",
    bullets(s.shows),
    "Does:",
    bullets(s.does),
    `Permissions: ${s.permissions.join(", ") || "signed in"}.`,
    `Endpoints that already exist: ${s.api.join(", ")}.`,
    `Same work on the web: ${s.web}. Read that screen first and keep its rules and wording.`,
    `Without a connection: ${s.offline}.`,
    `Not on the phone: ${s.notOnPhone}.`,
    `Mock-up: project-management/public/mobile/${s.key}.webp. Open it and match it.`,
    `1. cd project-management && npm run agent-task -- start-page "${s.route}"   (takes the screen, prints the brief and the PR title). Branch feature/<BE#>-mobile-${s.key} from origin/develop.`,
    "2. Check what exists on develop and build only what is missing: backend gap (if any) → data hooks → screen → tests → docs.",
    `3. One PR into develop with "Hub tasks: #<BE> #<FE>", then npm run agent-task -- finish-page "${s.route}" "what changed · PR link · how verified", before the merge.`,
    MOBILE_BAR,
    MOBILE_RULES,
    RULES,
    AUTONOMY,
  ].join("\n");
}

export const MOBILE_ALL_PROMPT = [
  PREFLIGHT,
  "You build the Marunthagam mobile app with the rest of the team, one piece at a time, until nothing is free.",
  `Read in this order: ${MOBILE_READ.join(" · ")}.`,
  "LOOP:",
  "1. cd project-management && npm run agent-task -- mobile   (foundation and screens in build order, who holds what, and the NEXT line).",
  `2. Take the NEXT one. A foundation part (${MOBILE.foundation[0].id}…): npm run agent-task -- mobile <id>, then start <card#>. A screen: npm run agent-task -- start-page "<route>". Never take one that somebody else holds.`,
  "3. Build it with .claude/skills/build-mobile-screen (or .agent/workflows/build-mobile-screen.md): one branch, one PR, then review or finish-page.",
  "4. Go back to step 1. Stages go in order: do not start a screen before the foundation parts it needs are merged.",
  MOBILE_BAR,
  MOBILE_RULES,
  RULES,
  AUTONOMY,
].join("\n");

/** Used by Pages + prompts, so a phone screen gets its own prompt there too. Null when the route is not in the plan. */
export function mobilePagePrompt(r: PageRow, held: string): string | null {
  const s = mobileScreen(r.page.route);
  return s ? screenPrompt(s, held) : null;
}
