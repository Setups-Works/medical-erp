import { Badge } from "@marunthagam/ui";
import { adjustmentStatus } from "../utils";

/** A status in words and colour (never colour alone). */
export function AdjustmentStatusBadge({ status }: { status: string | undefined }) {
  const s = adjustmentStatus(status);
  return <Badge tint={s.tint}>{s.label}</Badge>;
}
