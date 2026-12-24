"use client";

import { useState } from "react";
import type { BannedDrug, BannedDrugOptions } from "@marunthagam/api-client";
import { Badge, Button, Sheet, formatDate } from "@marunthagam/ui";
import { isLifted, targetText } from "../bannedDrugs";
import { BannedDrugLiftDialog } from "./BannedDrugLiftDialog";

function Row({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <div className="grid gap-0.5 border-b border-line py-3 last:border-b-0 sm:grid-cols-[160px_minmax(0,1fr)] sm:gap-3">
      <dt className="text-[12.5px] text-ink-3">{label}</dt>
      <dd className="min-w-0 break-words text-[13.5px] text-ink">{children}</dd>
    </div>
  );
}

/**
 * One entry in the right-side drawer: what the notice says and, once lifted, when and why. An active entry has a
 * "Lift this entry" button for people who may manage the list; there is no edit or delete (a wrong entry is lifted with a
 * note and entered again). Esc closes.
 */
export function BannedDrugDetails({ entry, options, canManage, onClose, onChanged }: { entry: BannedDrug; options?: BannedDrugOptions; canManage: boolean; onClose: () => void; onChanged: (e: BannedDrug) => void }) {
  const [lifting, setLifting] = useState(false);
  const lifted = isLifted(entry);
  return (
    <>
      <Sheet open onOpenChange={(o) => !o && !lifting && onClose()} title={entry.title ?? "Entry"} description={`${entry.kind === "RECALLED" ? "Recalled" : "Banned"} · ${lifted ? "Lifted" : "Active"}`}>
        <div data-testid="banned-details">
          <dl>
            <Row label="Status">
              <Badge tint={lifted ? "slate" : "red"}>{lifted ? "Lifted" : "Active"}</Badge>
            </Row>
            <Row label="Medicine and batch">{targetText(entry)}</Row>
            <Row label="Notice number">{entry.referenceNo}</Row>
            <Row label="Notice date">{formatDate(entry.notifiedOn)}</Row>
            {entry.sourceNote && <Row label="Where it was read">{entry.sourceNote}</Row>}
            {entry.reason && <Row label="Reason">{entry.reason}</Row>}
            <Row label="Recorded on">{formatDate(entry.createdAt)}</Row>
            {lifted && <Row label="Lifted on">{formatDate(entry.liftedOn)}</Row>}
            {lifted && entry.liftedNote && <Row label="Why it was lifted">{entry.liftedNote}</Row>}
          </dl>
          {!entry.itemId && <p className="mt-3 text-[12.5px] text-ink-3">Not linked to a medicine in your list, so a billing check can&rsquo;t find it yet.</p>}
          {canManage && !lifted && (
            <div className="mt-4">
              <Button variant="outline" onClick={() => setLifting(true)} data-testid="banned-lift">
                Lift this entry
              </Button>
            </div>
          )}
        </div>
      </Sheet>
      {lifting && (
        <BannedDrugLiftDialog
          entry={entry}
          options={options}
          onClose={() => setLifting(false)}
          onLifted={(e) => {
            setLifting(false);
            onChanged(e);
          }}
        />
      )}
    </>
  );
}
