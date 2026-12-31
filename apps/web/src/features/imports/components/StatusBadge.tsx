import { Badge } from "@marunthagam/ui";
import type { ImportJobView } from "@marunthagam/api-client";
import { statusMeta } from "../utils";

/** The job's state in words (UPLOADED … DISCARDED are the API's; the labels are ours). */
export function StatusBadge({ status }: { status: ImportJobView["status"] }) {
  const m = statusMeta(status);
  return (
    <Badge tint={m.tint}>
      <span data-testid="job-status" data-status={status}>
        {m.label}
      </span>
    </Badge>
  );
}
