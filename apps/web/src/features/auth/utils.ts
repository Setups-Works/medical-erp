import type { Checklist } from "@marunthagam/api-client";

/** Only same-app relative paths may be used as ?next= targets (no open redirects to other sites). */
export function safeNext(next: string | null | undefined): string | null {
  if (!next || !next.startsWith("/") || next.startsWith("//") || next.includes("\\")) return null;
  return next;
}

/** Where a signed-in person lands: the dashboard once live, else the step to resume (AUT-15). */
export function landingPath(checklist: Checklist | undefined): string {
  if (!checklist) return "/onboarding/";
  if (checklist.live) return "/dashboard/";
  const next = checklist.steps?.find((s) => s.code === checklist.nextStep);
  if (checklist.nextStep === "GO_LIVE") return "/onboarding/go-live/";
  return withSlash(next?.route ?? "/onboarding");
}

export const withSlash = (path: string) => (path.endsWith("/") ? path : `${path}/`);

/** Masks an email for "we sent a link to …": ow•••@example.in */
export function maskEmail(email: string): string {
  const [user = "", domain = ""] = email.split("@");
  return `${user.slice(0, 2)}•••@${domain}`;
}

/** A business's sign-on key, alone or inside its sign-in link (`…/login/?sso=key`). */
export function ssoKeyFrom(text: string): string | undefined {
  const value = text.trim();
  return /^[A-Za-z0-9_-]{1,32}$/.test(value) ? value : /[?&]sso=([A-Za-z0-9_-]{1,32})(?:&|#|$)/.exec(value)?.[1];
}
