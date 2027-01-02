"use client";

import { useState } from "react";
import { Button, Dialog, FormError, Label, Textarea } from "@/components/ui";
import { cn } from "@/lib/cn";
import type { UserT } from "@/lib/types";

export type Severity = "critical" | "major" | "minor";
export type Report = { note: string; severity?: Severity; assignee?: string };
const SEVERITY: { key: Severity; label: string; help: string }[] = [
  { key: "critical", label: "Critical", help: "Wrong money or stock, lost data, or one business sees another." },
  { key: "major", label: "Major", help: "A feature does not work." },
  { key: "minor", label: "Minor", help: "Wording or looks." },
];
const TEXT = {
  bug: { title: "Report a bug", label: "What happened?", hint: "What you saw instead. Paste the exact error text and amounts.", save: "Save bug" },
  blocked: { title: "Could not test", label: "What stopped you?", hint: "For example: cannot open the page, no test data.", save: "Save" },
  skipped: { title: "Skip this check", label: "Why does it not apply?", hint: "For example: this page has no list.", save: "Skip" },
};

/** Asks for the words behind a Bug, Blocked or Skipped result. A new bug also needs a severity and who fixes it. */
export function ResultDialog({ kind, check, users, owner, existing, draft = "", onSave, onClose }: { kind: keyof typeof TEXT; check: string; users: UserT[]; owner?: string; existing?: number; draft?: string; onSave: (r: Report) => Promise<void>; onClose: () => void }) {
  const [note, setNote] = useState(draft);
  const [severity, setSeverity] = useState<Severity>("major");
  const [assignee, setAssignee] = useState(owner ?? "");
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const t = TEXT[kind];
  const fresh = kind === "bug" && !existing;

  async function save(e: React.FormEvent) {
    e.preventDefault();
    if (note.trim().length < 3) return setError(kind === "bug" ? "Write what went wrong." : "Write why, in a few words.");
    setBusy(true);
    setError("");
    try {
      await onSave({ note: note.trim(), ...(fresh ? { severity, assignee: assignee || undefined } : {}) });
    } catch (err) {
      setError(err instanceof Error ? err.message : "Couldn’t save. Try again.");
      setBusy(false);
    }
  }

  return (
    <Dialog open onOpenChange={(o) => !o && onClose()} title={t.title} description={check}>
      <form onSubmit={save} className="space-y-4">
        <label className="block">
          <Label>{t.label}</Label>
          <Textarea autoFocus rows={4} maxLength={4000} value={note} onChange={(e) => setNote(e.target.value)} placeholder={t.hint} />
        </label>
        {existing && <p className="text-[13px] text-ink-3">This is added to the existing card #{existing}.</p>}
        {fresh && (
          <>
            <fieldset>
              <legend className="mb-1.5 text-[12.5px] font-medium text-ink-3">How bad is it?</legend>
              <div className="flex gap-1.5" role="radiogroup" aria-label="How bad is it?">
                {SEVERITY.map((s) => (
                  <button key={s.key} type="button" role="radio" aria-checked={severity === s.key} onClick={() => setSeverity(s.key)} className={cn("h-8 flex-1 rounded-ctl text-[13px] font-medium shadow-[inset_0_0_0_1px_var(--line-2)] hover:bg-hover", severity === s.key && "bg-ink text-paper shadow-none hover:bg-ink")}>
                    {s.label}
                  </button>
                ))}
              </div>
              <p className="mt-1.5 text-[12.5px] text-ink-3">{SEVERITY.find((s) => s.key === severity)!.help}</p>
            </fieldset>
            <label className="block">
              <Label>Who should fix it?</Label>
              <select value={assignee} onChange={(e) => setAssignee(e.target.value)} className="h-9 w-full rounded-ctl bg-raised px-3 text-[14px] shadow-[inset_0_0_0_1px_var(--line-2)]">
                <option value="">Decide later</option>
                {users.map((u) => (
                  <option key={u.id} value={u.id}>
                    {u.name}
                  </option>
                ))}
              </select>
            </label>
          </>
        )}
        <FormError>{error}</FormError>
        <div className="flex justify-end gap-2">
          <Button type="button" onClick={onClose}>
            Cancel
          </Button>
          <Button type="submit" variant={kind === "bug" ? "danger" : "primary"} disabled={busy}>
            {busy ? "Saving…" : t.save}
          </Button>
        </div>
      </form>
    </Dialog>
  );
}
