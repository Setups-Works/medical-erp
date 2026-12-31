"use client";

import type { CreditListRow } from "@marunthagam/api-client";
import { Badge, Button, Callout, Sheet, formatInstantInZone } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useCreditHistory } from "../queries";
import { historyLine } from "../utils";

const ZONE = "Asia/Kolkata";
const KIND_WORDS: Record<string, string> = { TERMS_CHANGED: "Terms", OVERRIDE_GRANTED: "Override", OVERRIDE_REVOKED: "Override", OVERRIDE_USED: "Override" };

/** Who changed this customer's limit or days, and every override: newest first, with the reason given (from the audit log). */
export function CreditHistorySheet({ row, open, onOpenChange }: { row: CreditListRow | null; open: boolean; onOpenChange: (open: boolean) => void }) {
  const history = useCreditHistory(row?.id ?? "", open);
  const entries = history.data ?? [];
  return (
    <Sheet open={open} onOpenChange={onOpenChange} title={row ? `Credit history: ${row.name}` : "Credit history"} description="Changes to the limit and days, and overrides, newest first.">
      {history.isError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void history.refetch()} data-testid="history-retry">
              Try again
            </Button>
          }
        >
          {problemMessage(history.error, "Couldn't load the history.")}
        </Callout>
      ) : history.isPending ? (
        <div className="flex flex-col gap-2" aria-busy="true" aria-label="Loading">
          {[0, 1, 2].map((i) => (
            <div key={i} className="h-14 animate-pulse rounded-ctl bg-hover" />
          ))}
        </div>
      ) : entries.length === 0 ? (
        <p className="text-[13.5px] text-ink-3" data-testid="history-empty">
          Nothing has changed yet.
        </p>
      ) : (
        <ol className="flex flex-col divide-y divide-line" data-testid="credit-history">
          {entries.map((e) => (
            <li key={e.id} className="flex flex-col gap-1 py-3">
              <span className="flex items-center gap-2 text-[12px] text-ink-3">
                <Badge tint={e.kind === "TERMS_CHANGED" ? "slate" : "blue"}>{KIND_WORDS[e.kind ?? ""] ?? "Change"}</Badge>
                <span className="tabular-nums">{formatInstantInZone(e.at, ZONE)}</span>
                {e.by && <span>by {e.by}</span>}
              </span>
              <span className="text-[13.5px] text-ink">{historyLine(e)}</span>
              {e.reason && <span className="text-[12.5px] text-ink-3">Reason: {e.reason}</span>}
            </li>
          ))}
        </ol>
      )}
    </Sheet>
  );
}
