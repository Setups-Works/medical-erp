"use client";

import { useState } from "react";
import { toast } from "sonner";
import { Button, Dialog, DialogContent, Field, Input } from "@marunthagam/ui";
import { deviceBridge, type BackupResult } from "@/lib/desktopDevice";
import { passphraseProblem } from "./backup";

const FAILED: Record<string, string> = {
  passphrase: "Use at least 10 characters.",
  unreadable: "That file couldn't be opened. Check the passphrase.",
};

/** Desktop only (DSK-06): save the bills that haven't reached Marunthagam to a protected file, or put them back. */
export function OfflineBackupDialog({ open, onOpenChange }: { open: boolean; onOpenChange: (open: boolean) => void }) {
  const [passphrase, setPassphrase] = useState("");
  const [again, setAgain] = useState("");
  const [problem, setProblem] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function run(kind: "export" | "restore") {
    const backup = deviceBridge()?.backup;
    if (!backup) return setProblem("Needs the desktop app with this computer registered.");
    // A new file needs the passphrase typed twice: a typo would make it unreadable.
    const wrong = passphraseProblem(passphrase, kind === "export" ? again : passphrase);
    if (wrong) return setProblem(wrong);
    setProblem(null);
    setBusy(true);
    const result: BackupResult = await backup[kind](passphrase);
    setBusy(false);
    if (result.ok) {
      toast.success(kind === "export" ? `Saved ${result.bills} waiting bills to the file.` : `Put ${result.bills} bills back in the queue.`);
      setPassphrase("");
      setAgain("");
      onOpenChange(false);
    } else if (result.reason !== "cancelled") setProblem(FAILED[result.reason ?? ""] ?? "That didn't work.");
  }

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent title="Offline backup" data-testid="offline-backup">
        <div className="flex flex-col gap-3">
          <p className="text-[13px] text-ink-3">For emergencies: keeps a copy of bills made without a connection. Without the passphrase the file can&rsquo;t be opened.</p>
          <Field label="Passphrase" error={problem ?? undefined}>
            <Input type="password" autoComplete="new-password" value={passphrase} onChange={(e) => setPassphrase(e.target.value)} data-testid="backup-passphrase" />
          </Field>
          <Field label="Type it again" hint="Only needed when saving a new file.">
            <Input type="password" autoComplete="new-password" value={again} onChange={(e) => setAgain(e.target.value)} data-testid="backup-again" />
          </Field>
          <div className="flex flex-wrap justify-end gap-2">
            <Button variant="outline" onClick={() => void run("restore")} disabled={busy} data-testid="backup-restore">Restore from a file</Button>
            <Button onClick={() => void run("export")} loading={busy} data-testid="backup-export">Save backup file</Button>
          </div>
        </div>
      </DialogContent>
    </Dialog>
  );
}
