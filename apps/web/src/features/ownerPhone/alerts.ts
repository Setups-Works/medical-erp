/** Pure rules of the phone alerts (MOB-01). No browser access here, so they are unit-tested. */

/** One thing that may be announced: an unread notification or a request waiting for a decision. */
export type Alert = { key: string; title: string };

/** What arrived since the last look. The first look (`seen` null) is what is already on screen, so nothing is announced. */
export function newAlerts(seen: ReadonlySet<string> | null, current: readonly Alert[]): Alert[] {
  return seen === null ? [] : current.filter((a) => !seen.has(a.key));
}

/** One message for what arrived, so several never stack up on the phone. Titles only: a lock screen is not private. */
export function alertMessage(fresh: readonly Alert[]): { title: string; body: string } | null {
  const first = fresh[0];
  if (!first) return null;
  return fresh.length === 1 ? { title: "Marunthagam", body: first.title } : { title: "Marunthagam", body: `${fresh.length} new alerts` };
}
