import { formatDayLong } from "@marunthagam/ui/format";
import { translate } from "@marunthagam/ui/i18n";

/** By the phone's own clock. The first name only: the line is short. */
export function greeting(now: Date, fullName: string | undefined): string {
  const hour = now.getHours();
  const words = translate(hour < 12 ? "Good morning" : hour < 17 ? "Good afternoon" : "Good evening");
  const first = fullName?.trim().split(/\s+/)[0];
  return first ? `${words}, ${first}` : words;
}

/** "Saturday, 2 January", by the phone's own clock too. */
export const today = (now: Date) => formatDayLong(new Date(now.getTime() - now.getTimezoneOffset() * 60_000).toISOString().slice(0, 10));
