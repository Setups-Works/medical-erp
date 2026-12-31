"use client";

import Link from "next/link";
import type { SupplierClaimDetail } from "@marunthagam/api-client";
import { Badge, Button, Callout, Sheet, Skeleton, Table, TBody, Td, Th, THead, Tr, formatDate, formatMoney, StatusText } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useClaim, useClaimAction } from "../claimQueries";
import { CLAIM_NOT_BUILT, canAnswerClaim, canCancelClaim, canEditClaim, canSendClaim, claimErrorMessage, claimStatus, editClaimHref } from "../claimUtils";
import type { ClaimDialogMode, ClaimRef } from "./ClaimActionDialog";

const ref = (c: SupplierClaimDetail): ClaimRef => ({ id: c.id ?? "", docNo: c.docNo ?? "", version: c.version ?? 0, docDate: c.docDate ?? "" });

/**
 * One supplier claim in the side drawer: who and where, the batches claimed (an Expired badge when the batch was already
 * past expiry on the claim date), the total, the credit note once it arrives, and for people who can manage claims the
 * next step: Mark as sent, then Record credit note or Supplier refused; Edit and Cancel while it is still open. Fetched only while open.
 */
export function ClaimDrawer({ id, onClose, canManage, onDialog, onSent }: { id: string | null; onClose: () => void; canManage: boolean; onDialog: (mode: ClaimDialogMode, claim: ClaimRef) => void; onSent: (docNo: string) => void }) {
  const claim = useClaim(id);
  const send = useClaimAction();
  const c = claim.data;
  const status = claimStatus(c?.status);

  const markSent = async (row: SupplierClaimDetail) => {
    try {
      await send.mutateAsync({ id: row.id ?? "", version: row.version ?? 0, action: { kind: "submit" } });
      onSent(row.docNo ?? "");
    } catch {
      // The message is shown from send.error below.
    }
  };

  return (
    <Sheet open={id !== null} onOpenChange={(open) => !open && onClose()} title={c?.docNo ? `Supplier claim ${c.docNo}` : "Supplier claim"} description={c?.supplier?.name} className="sm:max-w-[920px]">
      {claim.isError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void claim.refetch()}>
              Try again
            </Button>
          }
        >
          {problemMessage(claim.error, "Couldn't open this claim.")}
        </Callout>
      ) : !c ? (
        <Skeleton className="h-48" />
      ) : (
        <div className="flex flex-col gap-5" data-testid="clm-drawer">
          <div className="flex flex-wrap items-center gap-2">
            <StatusText tint={status.tint}>{status.label}</StatusText>
            {canManage && (
              <span className="ml-auto flex flex-wrap gap-2">
                {canSendClaim(c.status) && (
                  <Button size="sm" loading={send.isPending} onClick={() => void markSent(c)} data-testid="clm-drawer-send">
                    Mark as sent
                  </Button>
                )}
                {canAnswerClaim(c.status) && (
                  <>
                    <Button size="sm" onClick={() => onDialog("settle", ref(c))} data-testid="clm-drawer-settle">
                      Record credit note
                    </Button>
                    <Button size="sm" variant="outline" onClick={() => onDialog("reject", ref(c))} data-testid="clm-drawer-reject">
                      Supplier refused
                    </Button>
                  </>
                )}
                {canEditClaim(c.status) && (
                  <Link href={editClaimHref(c.id ?? "")} className="inline-flex h-8 items-center rounded-ctl border border-line px-3 text-[13px] font-medium text-ink hover:bg-hover pointer-coarse:h-10" data-testid="clm-drawer-edit">
                    Edit claim
                  </Link>
                )}
                {canCancelClaim(c.status) && (
                  <Button size="sm" variant="outline" onClick={() => onDialog("cancel", ref(c))} data-testid="clm-drawer-cancel">
                    Cancel claim
                  </Button>
                )}
              </span>
            )}
          </div>
          {send.isError && (
            <Callout tone="critical">
              <span data-testid="clm-drawer-error">{claimErrorMessage(send.error, "Couldn't mark the claim as sent. Try again.")}</span>
            </Callout>
          )}
          <dl className="grid grid-cols-[auto_1fr] gap-x-6 gap-y-1.5 text-[13.5px]">
            <Row label="Supplier" value={[c.supplier?.name, c.supplier?.code].filter(Boolean).join(" · ")} />
            <Row label="Branch" value={c.branchName} />
            <Row label="Claim for" value={c.claimTypeLabel} />
            <Row label="Raised on" value={formatDate(c.docDate)} />
            {c.submittedAt && <Row label="Sent to supplier" value={formatDate(c.submittedAt)} />}
            {c.creditNoteNo && <Row label="Credit note" value={`${c.creditNoteNo}${c.creditNoteDate ? ` · ${formatDate(c.creditNoteDate)}` : ""}`} />}
            {c.creditAmount && <Row label="Credit received" value={formatMoney(c.creditAmount)} />}
            {c.closedAt && <Row label={c.status === "REJECTED" ? "Refused" : "Cancelled"} value={formatDate(c.closedAt)} />}
            {c.closeReason && <Row label="Reason" value={c.closeReason} />}
            {c.notes && <Row label="Notes" value={c.notes} />}
          </dl>
          <Table aria-label="Claim batches" data-testid="clm-drawer-lines">
            <THead>
              <tr>
                <Th>Medicine</Th>
                <Th>Batch</Th>
                <Th>Expiry</Th>
                <Th numeric>Qty</Th>
                <Th numeric>Rate</Th>
                <Th numeric>Amount</Th>
              </tr>
            </THead>
            <TBody>
              {(c.lines ?? []).map((l) => (
                <Tr key={l.lineNo}>
                  <Td>
                    {l.itemName}
                    {l.itemCode && <span className="ml-2 font-mono text-[12px] text-ink-3">{l.itemCode}</span>}
                    {l.notes && <span className="mt-0.5 block text-[12px] text-ink-3">{l.notes}</span>}
                  </Td>
                  <Td>
                    <span className="font-mono text-[12.5px]">{l.batchNo}</span>
                  </Td>
                  <Td>
                    {formatDate(l.expiryDate)}
                    {l.expired && (
                      <span className="ml-2 inline-block align-middle">
                        <Badge tint="red">Expired</Badge>
                      </span>
                    )}
                  </Td>
                  <Td numeric>{l.qty}</Td>
                  <Td numeric>{formatMoney(l.rate)}</Td>
                  <Td numeric>{formatMoney(l.amount)}</Td>
                </Tr>
              ))}
            </TBody>
          </Table>
          <dl className="ml-auto grid grid-cols-[auto_auto] gap-x-6 gap-y-1 text-[13.5px]" data-testid="clm-drawer-totals">
            <dt className="font-medium text-ink">Total claimed</dt>
            <dd className="text-right font-mono font-medium tabular-nums text-ink" data-testid="clm-drawer-total">{formatMoney(c.claimedTotal)}</dd>
          </dl>
          <p className="text-[12.5px] text-ink-3">{CLAIM_NOT_BUILT}</p>
        </div>
      )}
    </Sheet>
  );
}

function Row({ label, value }: { label: string; value?: string }) {
  return (
    <>
      <dt className="text-ink-3">{label}</dt>
      <dd className="min-w-0 break-words text-ink">{value || "—"}</dd>
    </>
  );
}
