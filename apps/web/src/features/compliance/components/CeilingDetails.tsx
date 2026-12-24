"use client";

import { useState } from "react";
import type { CeilingEntry } from "@marunthagam/api-client";
import { Badge, Button, Sheet, formatDate } from "@marunthagam/ui";
import { entryStatus, formatPrice, periodText } from "../utils";
import { EndCeilingDialog } from "./EndCeilingDialog";

const Row = ({ label, children }: { label: string; children: React.ReactNode }) => (
  <div className="flex flex-col gap-0.5 sm:grid sm:grid-cols-[160px_minmax(0,1fr)] sm:gap-3">
    <dt className="text-[12.5px] text-ink-3">{label}</dt>
    <dd className="min-w-0 break-words text-[13.5px] text-ink">{children}</dd>
  </div>
);

/**
 * Details of one saved ceiling price in the right-side drawer. A saved entry is never edited or deleted: while it has
 * no end date, "End this entry" sets one (after a confirmation). Needs compliance.ceiling.manage to end.
 */
export function CeilingDetails({ entry, canManage, onClose, onChanged }: { entry: CeilingEntry | null; canManage: boolean; onClose: () => void; onChanged: (e: CeilingEntry) => void }) {
  const [ending, setEnding] = useState(false);
  const status = entry ? entryStatus(entry) : null;
  return (
    <>
      <Sheet open={entry !== null} onOpenChange={(o) => !o && onClose()} title={entry?.itemName ?? "Ceiling price"} description="NPPA / DPCO ceiling price, entered by your pharmacy.">
        {entry && status && (
          <div className="flex flex-1 flex-col gap-4 overflow-y-auto p-5" data-testid="ceiling-details">
            <dl className="flex flex-col gap-3">
              <Row label="Status">
                <Badge tint={status.tint}>{status.label}</Badge>
              </Row>
              <Row label="Ceiling price">
                <span className="font-mono tabular-nums">{formatPrice(entry.ceilingPrice)}</span> <span className="text-ink-3">per pack, excluding GST</span>
              </Row>
              <Row label="Applies">{periodText(entry, formatDate)}</Row>
              <Row label="Notification number">{entry.notificationNo}</Row>
              <Row label="Notification date">{formatDate(entry.notificationDate)}</Row>
              <Row label="Note">{entry.note || "—"}</Row>
            </dl>
            <p className="text-[12.5px] text-ink-3">A saved entry is never edited or deleted. To change a price, end this entry and add a new one starting the next day.</p>
            {canManage && !entry.validTo && (
              <div className="flex justify-end">
                <Button variant="outline" onClick={() => setEnding(true)} data-testid="ceiling-end">
                  End this entry
                </Button>
              </div>
            )}
          </div>
        )}
      </Sheet>
      {entry && ending && (
        <EndCeilingDialog
          entry={entry}
          onClose={() => setEnding(false)}
          onEnded={(e) => {
            setEnding(false);
            onChanged(e);
          }}
        />
      )}
    </>
  );
}
