"use client";

import Link from "next/link";
import { useState } from "react";
import type { PurchaseInvoiceSummary } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, EmptyState, Pagination, ReportPage, Skeleton, formatDate, formatMoney } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { usePurchaseInvoice } from "../entryQueries";
import { billFindings } from "../entryTotals";
import { INVOICE_PAGE_SIZE, useInvoices } from "../queries";
import { useDocEyebrow } from "@/features/branches/useDocEyebrow";

/**
 * Purchase verification (/purchase/verification, PUR-14): the supplier bills not yet in stock, each with what the server
 * found wrong with it (rate contract, look-alike bill, supplier GST). Posting happens on the invoice itself.
 */
export function PurchaseVerificationScreen() {
  const permissions = usePermissions();
  const eyebrow = useDocEyebrow("Purchase");
  const canView = permissions.has("purchase.invoice.view");
  const denied = !permissions.isPending && !permissions.isError && !canView;
  const [page, setPage] = useState(0);
  const drafts = useInvoices({ status: "DRAFT" }, page, canView);
  const rows = drafts.data?.items ?? [];

  const header = {
    eyebrow,
    title: "Purchase verification",
    
  };

  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see purchase invoices. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }

  return (
    <ReportPage
      {...header}
      footer={<Pagination page={page} size={INVOICE_PAGE_SIZE} totalItems={drafts.data?.totalItems ?? 0} totalPages={drafts.data?.totalPages ?? 0} onPageChange={setPage} busy={drafts.isFetching} noun="bills" />}
    >
      <div className="flex flex-col gap-3" data-testid="purchase-verification">
        {drafts.isError ? (
          <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void drafts.refetch()}>Try again</Button>}>
            {problemMessage(drafts.error, "Couldn't load the bills to check.")}
          </Callout>
        ) : drafts.isPending ? (
          <Skeleton className="h-48" />
        ) : rows.length === 0 ? (
          <EmptyState title="No bill is waiting to be checked. Draft purchase invoices show here." />
        ) : (
          rows.map((r) => <BillCard key={r.id} bill={r} />)
        )}
      </div>
    </ReportPage>
  );
}

function BillCard({ bill }: { bill: PurchaseInvoiceSummary }) {
  const detail = usePurchaseInvoice(bill.id ?? "");
  const findings = detail.data ? billFindings(detail.data) : [];
  return (
    <Card className="flex flex-col gap-2" data-testid="verify-bill">
      <div className="flex flex-wrap items-center gap-2">
        <span className="font-mono text-[13.5px] font-medium text-ink">{bill.docNo}</span>
        {detail.data && (findings.length ? <Badge tint="amber">{`${findings.length} to check`}</Badge> : <Badge tint="green">No problem found</Badge>)}
        <span className="ml-auto font-mono text-[13.5px] tabular-nums">{formatMoney(bill.grandTotal)}</span>
      </div>
      <p className="text-[12.5px] text-ink-3">
        {[bill.supplierName, bill.supplierInvoiceNo, bill.supplierInvoiceDate ? formatDate(bill.supplierInvoiceDate) : null, bill.branchName].filter(Boolean).join(" · ")}
      </p>
      {detail.isError && <p className="text-[12.5px] text-critical">{problemMessage(detail.error, "Couldn't check this bill.")}</p>}
      {findings.length > 0 && (
        <ul className="flex flex-col gap-0.5 text-[13.5px] text-ink-2">
          {findings.map((f) => (
            <li key={f}>{f}</li>
          ))}
        </ul>
      )}
      <Link href={`/purchase/invoices/new/?id=${bill.id}`} className="self-start text-[13px] underline hover:text-ink" aria-label={`Check and post ${bill.docNo}`}>
        Check and post
      </Link>
    </Card>
  );
}
