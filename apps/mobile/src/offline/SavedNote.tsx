import { Callout } from "@/ui";

const MINUTE = 60_000;
const count = (n: number, unit: string) => `${n} ${unit}${n === 1 ? "" : "s"}`;

/** "5 minutes ago". A time ahead of the phone's clock counts as now. */
export function ago(iso: string, now = Date.now()): string {
  const minutes = Math.floor((now - Date.parse(iso)) / MINUTE);
  if (minutes < 1) return "just now";
  if (minutes < 60) return `${count(minutes, "minute")} ago`;
  if (minutes < 48 * 60) return `${count(Math.floor(minutes / 60), "hour")} ago`;
  return `${count(Math.floor(minutes / 1440), "day")} ago`;
}

/** Above a list that came from the phone: says so, and how old it is. Nothing when it came from the server. */
export const SavedNote = ({ at }: { at: string | null | undefined }) => (at ? <Callout tone="warning">{`No connection. This was saved ${ago(at)}.`}</Callout> : null);
