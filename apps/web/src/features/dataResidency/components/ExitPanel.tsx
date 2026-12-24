"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { DataResidency } from "@marunthagam/api-client";
import { Badge, Button, Callout, ConfirmDialog, Field, Input, Textarea, formatDate, formatFileSize } from "@marunthagam/ui";
import { dataExitConfirmForm, dataExitRequestForm } from "@marunthagam/validation";
import { problemMessage } from "@/lib/problem";
import { useCancelExit, useCompleteExit, useDownloadExitFile, useExitCertificate, useRequestExit, useTakeExport } from "../queries";
import { CertificateView } from "./CertificateView";

/** Leaving Marunthagam in steps: ask, take the full export, wait out the cooling-off period, then type the business name to erase and get the certificate. */
export function ExitPanel({ status }: { status: DataResidency }) {
  const exit = status.exit ?? null;
  const open = exit?.status === "REQUESTED";
  const done = exit?.status === "COMPLETED";
  const canManage = status.canManage ?? false;
  const request = useRequestExit();
  const cancel = useCancelExit();
  const take = useTakeExport();
  const complete = useCompleteExit();
  const downloadExport = useDownloadExitFile("export");
  const [requestId] = useState(() => crypto.randomUUID());
  const [reason, setReason] = useState("");
  const [confirm, setConfirm] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [cancelling, setCancelling] = useState(false);
  const certificate = useExitCertificate(done ? (exit?.id ?? null) : null);

  const fail = (fallback: string) => (e: unknown) => setError(problemMessage(e, fallback));
  const ask = () => {
    const check = dataExitRequestForm.safeParse({ reason });
    if (!check.success) { setError(check.error.issues[0]?.message ?? "Check the reason."); return; }
    setError(null);
    request.mutate({ id: requestId, reason: reason.trim() || undefined }, { onSuccess: () => toast.success("Your request to leave is open."), onError: fail("Couldn’t open the request. Try again.") });
  };
  const erase = () => {
    const check = dataExitConfirmForm.safeParse({ confirm });
    if (!check.success) { setError(check.error.issues[0]?.message ?? "Type the business name."); return; }
    setError(null);
    complete.mutate({ id: exit?.id ?? "", confirm: confirm.trim() }, { onSuccess: () => toast.success("Your data was erased and the certificate is ready."), onError: fail("Couldn’t erase the data. Try again.") });
  };

  return (
    <div className="flex flex-col gap-3" data-testid="dr-exit">
      <h2 className="text-[13px] font-medium text-ink">Leaving Marunthagam</h2>
      {error && <Callout tone="critical" data-testid="dr-error">{error}</Callout>}
      {done && exit && (
        <>
          <Callout tone="success">Your data was erased on {formatDate((exit.completedAt ?? "").slice(0, 10))}. Certificate {exit.certificateNo}.</Callout>
          {certificate.data && <CertificateView certificate={certificate.data} id={exit.id ?? ""} />}
        </>
      )}
      {(!exit || exit.status === "CANCELLED") && (
        <>
          <p className="text-[13px] text-ink-3">If you stop using Marunthagam you can take everything out and have your data erased. Records the law makes you keep stay for the period above and are listed on the certificate. Nothing is erased until you have your export and the cooling-off period of {status.coolingOffDays} days is over.</p>
          {canManage ? (
            <>
              <Field label="Why are you leaving? (optional)" error={undefined}><Textarea value={reason} onChange={(e) => setReason(e.target.value)} rows={2} data-testid="dr-reason" /></Field>
              <div><Button variant="destructive" onClick={ask} loading={request.isPending} data-testid="dr-request">Ask to leave</Button></div>
            </>
          ) : <Callout tone="info">Only the business owner can ask to leave.</Callout>}
        </>
      )}
      {open && exit && (
        <>
          <div className="flex flex-wrap items-center gap-2 text-[13px] text-ink-2">
            <Badge tint="amber">Request open</Badge>
            <span>Asked {formatDate((exit.requestedAt ?? "").slice(0, 10))} by {exit.requestedBy}. {exit.coolingOff ? `Data can be erased from ${formatDate(exit.eraseAfter ?? "")}.` : "The cooling-off period is over."}</span>
          </div>
          <ol className="flex flex-col gap-3 text-[13.5px] text-ink-2">
            <li className="flex flex-col gap-2">
              <span className="font-medium text-ink">1. Take the full export</span>
              <span className="text-ink-3">A ZIP with every report and master you can export, plus a list of what is in it.{exit.exportedAt ? ` Last taken ${formatDate(exit.exportedAt.slice(0, 10))}: ${exit.exportFiles} files, ${formatFileSize(exit.exportSize ?? 0)}.` : ""}</span>
              {canManage && (
                <div className="flex flex-wrap gap-2">
                  <Button variant="outline" onClick={() => take.mutate(exit.id ?? "", { onError: fail("Couldn’t build the export. Try again.") })} loading={take.isPending} data-testid="dr-export">{exit.exportedAt ? "Take it again" : "Take the export"}</Button>
                  {exit.exportedAt && <Button variant="outline" onClick={() => downloadExport.mutate(exit.id ?? "", { onError: fail("Couldn’t download the export.") })} loading={downloadExport.isPending} data-testid="dr-download">Download</Button>}
                </div>
              )}
            </li>
            <li className="flex flex-col gap-2">
              <span className="font-medium text-ink">2. Erase the data and get the certificate</span>
              <span className="text-ink-3">Type the business name <strong className="text-ink">{status.confirmPhrase}</strong> to confirm. This can&rsquo;t be undone, and everyone is signed out for good.</span>
              {canManage && (
                <div className="flex flex-wrap items-end gap-2">
                  <Field label="Business name"><Input value={confirm} onChange={(e) => setConfirm(e.target.value)} data-testid="dr-confirm" /></Field>
                  <Button variant="destructive" onClick={erase} loading={complete.isPending} disabled={!exit.exportedAt || Boolean(exit.coolingOff) || confirm.trim() !== status.confirmPhrase} data-testid="dr-erase">Erase my data</Button>
                </div>
              )}
            </li>
          </ol>
          {canManage && <div><Button variant="ghost" onClick={() => setCancelling(true)} data-testid="dr-cancel">Cancel the request</Button></div>}
          <ConfirmDialog open={cancelling} onOpenChange={setCancelling} title="Cancel the request to leave?" description="Nothing is erased and your export copy is deleted. You can ask again later." confirmLabel="Cancel the request" cancelLabel="Keep it open" pending={cancel.isPending}
            onConfirm={() => cancel.mutate(exit.id ?? "", { onSuccess: () => setCancelling(false), onError: fail("Couldn’t cancel the request.") })} />
        </>
      )}
    </div>
  );
}
