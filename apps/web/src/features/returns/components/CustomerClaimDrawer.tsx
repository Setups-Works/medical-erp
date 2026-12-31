"use client";

import Link from "next/link";
import { Button, Callout, Sheet, Skeleton, Table, TBody, Td, Th, THead, Tr, formatDate, formatMoney, StatusText } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useCustomerClaim } from "../customerClaimQueries";
import { CUSTOMER_CLAIM_NOT_BUILT, canAnswerCustomerClaim, customerClaimStatus, editCustomerClaimHref } from "../customerClaimUtils";
import type { CustomerClaimDialogMode, CustomerClaimRef } from "./CustomerClaimActionDialog";

/**
 * One customer claim in the side drawer: who and where, what is claimed line by line, the total, the credit note once it
 * was given, and for people who can manage claims the next step while it is open: Resolve with credit note, Refuse
 * or Cancel. Fetched only while open.
 */
export function CustomerClaimDrawer({ id, onClose, canManage, onDialog }: { id: string | null; onClose: () => void; canManage: boolean; onDialog: (mode: CustomerClaimDialogMode, claim: CustomerClaimRef) => void }) {
  const claim = useCustomerClaim(id);
  const c = claim.data;
  const hasExpiry = (c?.lines ?? []).some((l) => Boolean(l.expiryDate));
  const status = customerClaimStatus(c?.status);

  return (
    <Sheet open={id !== null} onOpenChange={(open) => !open && onClose()} title={c?.docNo ? `Customer claim ${c.docNo}` : "Customer claim"} description={c?.customer?.name} className="sm:max-w-[920px]">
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
        <div className="flex flex-col gap-5" data-testid="ccl-drawer">
          <div className="flex flex-wrap items-center gap-2">
            <StatusText tint={status.tint}>{status.label}</StatusText>
            {canManage && canAnswerCustomerClaim(c.status) && (
              <span className="ml-auto flex flex-wrap gap-2">
                <Button size="sm" onClick={() => onDialog("resolve", { id: c.id ?? "", docNo: c.docNo ?? "", version: c.version ?? 0, docDate: c.docDate ?? "" })} data-testid="ccl-drawer-resolve">
                  Resolve with credit note
                </Button>
                <Link href={editCustomerClaimHref(c.id ?? "")} className="inline-flex h-8 items-center rounded-ctl border border-line px-3 text-[13px] font-medium text-ink hover:bg-hover pointer-coarse:h-10" data-testid="ccl-drawer-edit">
                  Edit claim
                </Link>
                <Button size="sm" variant="outline" onClick={() => onDialog("reject", { id: c.id ?? "", docNo: c.docNo ?? "", version: c.version ?? 0, docDate: c.docDate ?? "" })} data-testid="ccl-drawer-reject">
                  Refuse claim
                </Button>
                <Button size="sm" variant="outline" onClick={() => onDialog("cancel", { id: c.id ?? "", docNo: c.docNo ?? "", version: c.version ?? 0, docDate: c.docDate ?? "" })} data-testid="ccl-drawer-cancel">
                  Cancel claim
                </Button>
              </span>
            )}
          </div>
          <dl className="grid grid-cols-[auto_1fr] gap-x-6 gap-y-1.5 text-[13.5px]">
            <Row label="Customer" value={[c.customer?.name, c.customer?.code].filter(Boolean).join(" · ")} />
            <Row label="Branch" value={c.branchName} />
            <Row label="Claim for" value={c.claimTypeLabel} />
            <Row label="Their bill" value={c.invoiceRef} />
            {c.invoiceDate && <Row label="Bill date" value={formatDate(c.invoiceDate)} />}
            <Row label="Recorded on" value={formatDate(c.docDate)} />
            {c.creditNoteNo && <Row label="Credit note" value={`${c.creditNoteNo}${c.creditNoteDate ? ` · ${formatDate(c.creditNoteDate)}` : ""}`} />}
            {c.creditAmount && <Row label="Credit given" value={formatMoney(c.creditAmount)} />}
            {c.closedAt && <Row label={c.status === "REJECTED" ? "Refused" : "Cancelled"} value={formatDate(c.closedAt)} />}
            {c.closeReason && <Row label="Reason" value={c.closeReason} />}
            {c.notes && <Row label="Notes" value={c.notes} />}
          </dl>
          <Table aria-label="Claim lines" data-testid="ccl-drawer-lines">
            <THead>
              <tr>
                <Th>Medicine</Th>
                <Th>Batch</Th>
                {hasExpiry && <Th>Expiry</Th>}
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
                  <Td>{l.batchNo ? <span className="font-mono text-[12.5px]">{l.batchNo}</span> : <span className="text-ink-4">—</span>}</Td>
                  {hasExpiry && <Td>{l.expiryDate ? formatDate(l.expiryDate) : <span className="text-ink-4">—</span>}</Td>}
                  <Td numeric>{l.qty}</Td>
                  <Td numeric>{formatMoney(l.rate)}</Td>
                  <Td numeric>{formatMoney(l.amount)}</Td>
                </Tr>
              ))}
            </TBody>
          </Table>
          <dl className="ml-auto grid grid-cols-[auto_auto] gap-x-6 gap-y-1 text-[13.5px]" data-testid="ccl-drawer-totals">
            <dt className="font-medium text-ink">Total claimed</dt>
            <dd className="text-right font-mono font-medium tabular-nums text-ink" data-testid="ccl-drawer-total">{formatMoney(c.claimedTotal)}</dd>
          </dl>
          <p className="text-[12.5px] text-ink-3">{CUSTOMER_CLAIM_NOT_BUILT}</p>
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
