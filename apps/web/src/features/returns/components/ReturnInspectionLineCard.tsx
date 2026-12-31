"use client";

import { useState } from "react";
import type { ReturnInspectionLine, ReturnInspectionResultOption } from "@marunthagam/api-client";
import { Badge, Button, Input, Segmented, formatDate } from "@marunthagam/ui";
import { RETURN_INSPECTION_NOTE_MAX, returnInspectionSave } from "@marunthagam/validation";
import { useRecordInspection } from "../returnInspectionQueries";
import { INSPECTION_NO_MANAGE, expiryHint, inspectionChanged, inspectionCustomer, inspectionErrorMessage, isInspectionStale, plainQty, resultBadge, todayIso } from "../returnInspectionUtils";

type Props = {
  line: ReturnInspectionLine;
  results: ReturnInspectionResultOption[];
  noteMax: number;
  canManage: boolean;
  showBranch: boolean;
  onSaved: (message: string) => void;
  onReload: () => void;
};

/**
 * One returned line with the three choices (Saleable, Damaged, Expired), an optional note and Save. The choices are a
 * radio group: arrow keys move between them, Enter in the note saves. The batch's expiry is shown beside the choice, but
 * an Expired result is the pharmacist's word and is never checked against it. Saving sends the line's version (If-Match);
 * if someone else saved first the card says so and offers Reload. A line of a closed (posted or cancelled) return, or a
 * person without returns.inspection.manage, sees the choices disabled with the reason.
 */
export function ReturnInspectionLineCard({ line, results, noteMax, canManage, showBranch, onSaved, onReload }: Props) {
  const record = useRecordInspection();
  const saved = { result: line.inspectionResult ?? "", note: line.inspectionNote ?? "" };
  const [result, setResult] = useState(saved.result);
  const [note, setNote] = useState(saved.note);
  const [error, setError] = useState<string | null>(null);
  const [stale, setStale] = useState(false);

  const editable = canManage && Boolean(line.canInspect);
  const changed = inspectionChanged({ result: saved.result, note: saved.note }, { result, note });
  const noteIssue = returnInspectionSave.safeParse({ result: result || "x", note }).success ? undefined : `The note can be up to ${noteMax} characters.`;
  const expiry = expiryHint(line.batchExpiry, todayIso());
  const badge = resultBadge(line.inspectionResult, results.find((r) => r.code === line.inspectionResult)?.label);
  const reason = !line.canInspect ? "This return is closed, so the result can't be changed." : !canManage ? INSPECTION_NO_MANAGE : null;
  const options = results.map((r) => ({ value: r.code ?? "", label: r.label ?? "", disabled: !editable || record.isPending }));
  const noteId = `ri-note-${line.lineId}`;

  async function save() {
    if (!editable || !changed || noteIssue || record.isPending) return;
    setError(null);
    try {
      const done = await record.mutateAsync({ lineId: line.lineId ?? "", version: line.version ?? 0, result, note });
      const label = results.find((r) => r.code === done.inspectionResult)?.label ?? done.inspectionResult ?? "";
      onSaved(`${line.itemName} marked ${label.toLowerCase()}.`);
    } catch (e) {
      setStale(isInspectionStale(e));
      setError(inspectionErrorMessage(e, "Couldn't save the result. Try again."));
    }
  }

  const meta = [line.returnNo, line.salesInvoiceNo ? `Invoice ${line.salesInvoiceNo}` : null, inspectionCustomer(line.customerName), formatDate(line.returnDate), showBranch ? line.branchName : null].filter(Boolean).join(" · ");

  return (
    <li className="flex min-w-0 flex-col gap-3 px-4 py-3" data-testid="ri-line">
      <div className="flex min-w-0 flex-col gap-1">
        <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
          <span className="min-w-0 break-words text-[14px] font-medium text-ink" data-testid="ri-item">
            {line.itemName}
          </span>
          <span className="font-mono text-[13px] tabular-nums text-ink-2">Qty {plainQty(line.qty)}</span>
          {line.inspectionResult && (
            <Badge tint={badge.tint}>
              <span data-testid="ri-badge">{badge.label}</span>
            </Badge>
          )}
        </div>
        <div className="flex flex-wrap items-center gap-x-3 gap-y-0.5 text-[12.5px] text-ink-3">
          <span>{line.batchNo ? `Batch ${line.batchNo}` : "No batch"}</span>
          {expiry && (
            <span className={expiry.passed ? "font-medium text-critical" : undefined} data-testid="ri-expiry">
              {expiry.text}
            </span>
          )}
        </div>
        <p className="min-w-0 break-words text-[12.5px] text-ink-3" data-testid="ri-meta">
          {meta}
        </p>
        {line.inspectionResult && line.inspectedAt && (
          <p className="text-[12.5px] text-ink-3" data-testid="ri-inspected-by">
            Inspected{line.inspectedByName ? ` by ${line.inspectedByName}` : ""} on {formatDate(line.inspectedAt)}
          </p>
        )}
      </div>

      <div className="flex min-w-0 flex-col gap-2">
        <Segmented aria-label={`Condition of ${line.itemName}`} value={result} onValueChange={setResult} options={options} />
        <div className="flex min-w-0 flex-col gap-2 sm:flex-row sm:items-start">
          <div className="min-w-0 flex-1">
            <Input
              id={noteId}
              aria-label={`Note for ${line.itemName}`}
              aria-invalid={noteIssue ? true : undefined}
              value={note}
              maxLength={RETURN_INSPECTION_NOTE_MAX}
              disabled={!editable || record.isPending}
              placeholder="Note (optional)"
              onChange={(e) => setNote(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === "Enter") {
                  e.preventDefault();
                  void save();
                }
              }}
              data-testid="ri-note"
            />
            {noteIssue && <p className="mt-1 text-[12.5px] text-critical">{noteIssue}</p>}
          </div>
          <Button onClick={() => void save()} disabled={!editable || !changed || Boolean(noteIssue)} loading={record.isPending} data-testid="ri-save">
            Save result
          </Button>
        </div>
        {reason && (
          <p className="text-[12.5px] text-ink-3" data-testid="ri-reason">
            {reason}
          </p>
        )}
        {error && (
          <div className="flex flex-wrap items-center gap-2 text-[12.5px] text-critical" role="alert" data-testid="ri-error">
            <span>{error}</span>
            {stale && (
              <Button variant="outline" size="sm" onClick={onReload} data-testid="ri-reload">
                Reload
              </Button>
            )}
          </div>
        )}
      </div>
    </li>
  );
}
