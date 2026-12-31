import { Badge } from "@marunthagam/ui";
import { rateState, stateBadge } from "../utils";

/** Active, Ended or Starts later, in words (never colour alone). */
export function RateStateBadge({ row, today }: { row: { validFrom?: string; validTo?: string }; today: string }) {
  const b = stateBadge(rateState(row, today));
  return <Badge tint={b.tint}>{b.label}</Badge>;
}
