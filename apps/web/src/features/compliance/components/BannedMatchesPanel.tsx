"use client";

import { useState } from "react";
import type { BannedDrugMatch } from "@marunthagam/api-client";
import { Button, Callout, Card, Dialog, DialogContent, Field, Textarea, formatCount, formatDate } from "@marunthagam/ui";
import { toast } from "sonner";
import { problemMessage } from "@/lib/problem";
import { useBannedMatches, useDismissBannedMatch, useRecordBannedDrug } from "../queries";

const NOTE_MIN = 3;
const NOTE_MAX = 200;
type Decision = { match: BannedDrugMatch; act: "BLOCK" | "DISMISS"; key: string };

/**
 * The official banned list (section 26A notices that ship with Marunthagam or are loaded by its staff) against this pharmacy's medicines, by salts
 * only. A match blocks nothing: the pharmacist blocks the medicine (an entry on the list below) or says why it is not the
 * same one. Draws nothing until the list is loaded, and on a server that does not have it yet.
 */
export function BannedMatchesPanel({ canManage }: { canManage: boolean }) {
  const matches = useBannedMatches(true);
  const record = useRecordBannedDrug();
  const dismiss = useDismissBannedMatch();
  const [open, setOpen] = useState<Decision | null>(null);
  const [note, setNote] = useState("");
  const [error, setError] = useState<string | null>(null);
  const data = matches.data;
  if (!data?.listLoaded) return null;

  const items = data.items ?? [];
  const total = data.total ?? 0;
  const busy = record.isPending || dismiss.isPending;
  const start = (match: BannedDrugMatch, act: Decision["act"]) => {
    setNote("");
    setError(null);
    setOpen({ match, act, key: crypto.randomUUID() });
  };
  const decide = async () => {
    if (!open) return;
    const { match: m, act, key } = open;
    if (act === "DISMISS" && note.trim().length < NOTE_MIN) {
      setError(`Write a note of ${NOTE_MIN} to ${NOTE_MAX} characters.`);
      return;
    }
    setError(null);
    try {
      if (act === "BLOCK") {
        await record.mutateAsync({ key, body: { kind: "BANNED", title: m.title ?? "", itemId: m.itemId, referenceNo: m.referenceNo ?? "", notifiedOn: m.notifiedOn ?? "", sourceNote: "Official list loaded by Marunthagam" } });
        toast.success(`${m.itemName} is blocked.`);
      } else {
        await dismiss.mutateAsync({ noticeId: m.noticeId ?? "", itemId: m.itemId ?? "", note: note.trim() });
      }
      setOpen(null);
    } catch (e) {
      setError(problemMessage(e));
    }
  };

  return (
    <Card className="flex flex-col gap-3" data-testid="banned-matches">
      <div>
        <h2 className="text-[15px] font-medium text-ink">Check against the official list</h2>
        <p className="mt-0.5 text-[13px] text-ink-3">
          {`${formatCount(data.notices ?? 0)} notices, list dated ${formatDate(data.listDate ?? "")}. `}
          {total === 0 ? "None of your medicines has the same salts as a notice you haven’t decided on. Medicines without a composition can’t be compared." : `${formatCount(total)} of your medicines have the same salts as a banned drug. Strength and form are not compared: a notice may cover only an injection, a syrup or one strength, so read it before you decide.`}
        </p>
      </div>
      {items.length > 0 && (
        <ul className="flex flex-col divide-y divide-line">
          {items.map((m) => (
            <li key={`${m.noticeId}-${m.itemId}`} className="flex flex-wrap items-start gap-x-4 gap-y-2 py-3" data-testid="banned-match">
              <div className="min-w-0 flex-1 basis-64 break-words">
                <p className="text-[13.5px] font-medium text-ink">{m.itemName}</p>
                <p className="text-[12.5px] text-ink-3">{m.itemComposition}</p>
                <p className="text-[12.5px] text-ink-3">{`Notice ${m.referenceNo} · ${formatDate(m.notifiedOn ?? "")}: ${m.title || m.noticeComposition}`}</p>
              </div>
              {canManage && (
                <div className="flex flex-wrap gap-2">
                  <Button variant="ghost" size="sm" onClick={() => start(m, "DISMISS")} aria-label={`${m.itemName} is not the same medicine`} data-testid="banned-match-dismiss">
                    Not the same
                  </Button>
                  <Button variant="outline" size="sm" onClick={() => start(m, "BLOCK")} aria-label={`Block ${m.itemName}`} data-testid="banned-match-block">
                    Block it
                  </Button>
                </div>
              )}
            </li>
          ))}
        </ul>
      )}
      {total > items.length && <p className="text-[12.5px] text-ink-3">{`Showing the first ${formatCount(items.length)}. The next ones come up as you decide.`}</p>}
      {open && (
        <Dialog open onOpenChange={(o) => !o && !busy && setOpen(null)}>
          <DialogContent
            title={open.act === "BLOCK" ? `Block ${open.match.itemName}?` : "Not the same medicine?"}
            footer={
              <>
                <Button variant="outline" onClick={() => setOpen(null)} disabled={busy}>
                  Cancel
                </Button>
                <Button onClick={() => void decide()} loading={busy}>
                  {open.act === "BLOCK" ? "Block it" : "Save"}
                </Button>
              </>
            }
          >
          <div className="flex flex-col gap-3 text-[13.5px] text-ink-2">
            {open.act === "BLOCK" ? (
              <p>It can&rsquo;t be billed, dispatched, ordered or taken into stock until you lift the entry.</p>
            ) : (
              <Field label="Why" hint="For example: our strength is allowed by the notice." error={error ?? undefined} required>
                <Textarea rows={2} maxLength={NOTE_MAX} value={note} onChange={(e) => setNote(e.target.value)} data-testid="banned-match-note" />
              </Field>
            )}
            {open.act === "BLOCK" && error && <Callout tone="critical">{error}</Callout>}
          </div>
          </DialogContent>
        </Dialog>
      )}
    </Card>
  );
}
