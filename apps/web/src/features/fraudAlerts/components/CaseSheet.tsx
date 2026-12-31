"use client";

import { useState } from "react";
import { toast } from "sonner";
import { Badge, Button, Callout, Field, Skeleton, Textarea, formatDate } from "@marunthagam/ui";
import { fraudNoteForm } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { problemMessage } from "@/lib/problem";
import { useAddFraudNote, useFraudAlert, useSetFraudStatus } from "../queries";
import { STATUS_LABEL, STATUS_TINT } from "../utils";

/** One alert as a case: what was found, the notes so far, add a note, and move it to reviewing, dismissed or confirmed (each move needs a note; the last two are final). */
export function CaseSheet({ id, onClose }: { id: string; onClose: () => void }) {
  const detail = useFraudAlert(id);
  const addNote = useAddFraudNote();
  const setStatus = useSetFraudStatus();
  const [note, setNote] = useState("");
  const [error, setError] = useState<string | null>(null);
  const a = detail.data?.alert;
  const check = () => {
    const r = fraudNoteForm.safeParse({ note });
    if (!r.success) {
      setError(r.error.issues[0]?.message ?? "Write a note.");
      return false;
    }
    setError(null);
    return true;
  };
  const move = (status: string) => {
    if (!check() || !a) return;
    setStatus.mutate({ id, version: a.version ?? 0, status, note: note.trim() }, { onSuccess: () => { toast.success(`Case ${STATUS_LABEL[status]?.toLowerCase()}.`); setNote(""); }, onError: (e) => setError(problemMessage(e, "Couldn’t move the case.")) });
  };
  return (
    <FormSheet open title={a ? `${a.ruleLabel}: ${a.userName}` : "Fraud alert"} onClose={onClose}>
      <div className="flex flex-col gap-4" data-testid="fraud-case">
        {detail.isError ? <Callout tone="critical">{problemMessage(detail.error, "Couldn’t load the case.")}</Callout> : !a ? <Skeleton className="h-32" /> : (
          <>
            <div className="flex flex-wrap items-center gap-2"><Badge tint={STATUS_TINT[a.status ?? "OPEN"]}>{STATUS_LABEL[a.status ?? "OPEN"]}</Badge><span className="text-[12.5px] text-ink-3">Raised for {formatDate(a.day ?? "")}</span></div>
            <p className="text-[13.5px] text-ink-2" data-testid="fraud-detail">{a.detail}</p>
            <Callout tone="info">An alert is a lead, not proof. Look at the bills and the person&rsquo;s explanation before you decide.</Callout>
            <h3 className="text-[13px] font-medium text-ink">Notes</h3>
            <ul className="flex flex-col gap-2" data-testid="fraud-notes">
              {(detail.data?.notes ?? []).length === 0 && <li className="text-[13px] text-ink-3">No notes yet.</li>}
              {(detail.data?.notes ?? []).map((n) => (
                <li key={n.id} className="rounded-card px-3 py-2 text-[13px] shadow-[inset_0_0_0_1px_var(--line)]">
                  <span className="block whitespace-pre-line text-ink">{n.note}</span>
                  <span className="text-[12px] text-ink-3">{n.by} · {formatDate((n.at ?? "").slice(0, 10))} {(n.at ?? "").slice(11, 16)} UTC</span>
                </li>
              ))}
            </ul>
            {a.canWork && (
              <>
                {error && <Callout tone="critical" data-testid="fraud-case-error">{error}</Callout>}
                <Field label="Your note" hint="Every move needs a note: what you found or decided."><Textarea rows={3} maxLength={1000} value={note} onChange={(e) => setNote(e.target.value)} data-testid="fraud-note" /></Field>
                <div className="flex flex-wrap gap-2">
                  <Button variant="outline" size="sm" loading={addNote.isPending} onClick={() => check() && addNote.mutate({ id, note: note.trim() }, { onSuccess: () => { toast.success("Note added."); setNote(""); }, onError: (e) => setError(problemMessage(e, "Couldn’t add the note.")) })} data-testid="fraud-add-note">Add note only</Button>
                  {a.status === "OPEN" && <Button variant="outline" size="sm" onClick={() => move("REVIEWING")} loading={setStatus.isPending} data-testid="fraud-review">Start review</Button>}
                  <Button variant="outline" size="sm" onClick={() => move("DISMISSED")} loading={setStatus.isPending} data-testid="fraud-dismiss">Dismiss</Button>
                  <Button size="sm" onClick={() => move("CONFIRMED")} loading={setStatus.isPending} data-testid="fraud-confirm">Confirm</Button>
                </div>
              </>
            )}
          </>
        )}
      </div>
    </FormSheet>
  );
}
