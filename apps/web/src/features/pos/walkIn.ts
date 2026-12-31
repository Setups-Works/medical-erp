import { INDIAN_MOBILE_PATTERN } from "@marunthagam/validation";

/** POS-30: what the counter typed about a walk-in; all optional. */
export type WalkInDetails = { mobile: string; age: string; gender: string; address: string; consent: boolean };

export const NO_WALK_IN: WalkInDetails = { mobile: "", age: "", gender: "", address: "", consent: false };

export function walkInProblems(w: WalkInDetails) {
  return {
    mobile: w.mobile && !INDIAN_MOBILE_PATTERN.test(w.mobile) ? "Enter a 10-digit mobile number." : "",
    age: w.age && !(/^\d{1,3}$/.test(w.age) && Number(w.age) <= 130) ? "Enter an age from 0 to 130." : "",
    consent: w.mobile && !w.consent ? "Ask the customer before saving the mobile number." : "",
  };
}

/** Null while something is wrong, so the bill is not priced or saved; undefined when nothing was typed. */
export function walkInBody(w: WalkInDetails | undefined) {
  if (!w || !(w.mobile || w.age || w.gender || w.address.trim())) return undefined;
  if (Object.values(walkInProblems(w)).some(Boolean)) return null;
  return { mobile: w.mobile || undefined, age: w.age ? Number(w.age) : undefined, gender: w.gender || undefined, address: w.address.trim() || undefined, consent: w.consent };
}
