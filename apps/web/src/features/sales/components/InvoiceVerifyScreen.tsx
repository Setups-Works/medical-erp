"use client";

import { useSearchParams } from "next/navigation";
import { Badge, Callout, Skeleton, formatDate, formatMoney } from "@marunthagam/ui";
import { AuthHeading, AuthShell } from "@/features/auth/components/AuthShell";
import { problemMessage } from "@/lib/problem";
import { useInvoiceVerification } from "../queries";

/**
 * The page behind the printed QR (POS-25, /invoice-check?token=…): public, read only. It says whether the bill is a real
 * Marunthagam invoice and shows its number, date, total, status, shop and company. Nothing about the customer or the medicines.
 */
export function InvoiceVerifyScreen() {
  const token = useSearchParams().get("token");
  const check = useInvoiceVerification(token);
  const v = check.data;
  return (
    <AuthShell>
      <AuthHeading title="Check this invoice" />
      {!token ? (
        <Callout tone="critical" data-testid="verify-missing">This code is incomplete. Scan the QR on the bill again.</Callout>
      ) : check.isPending ? (
        <Skeleton className="h-40" aria-busy="true" />
      ) : check.isError || !v ? (
        <Callout tone="critical" data-testid="verify-notfound">{problemMessage(check.error, "We couldn't find an invoice for this code. Check that the bill is genuine.")}</Callout>
      ) : (
        <div className="flex flex-col gap-3" data-testid="verify-result">
          <Callout tone={v.status === "POSTED" ? "success" : "warning"}>
            {v.status === "POSTED" ? "This is a genuine invoice." : "This invoice was cancelled and is no longer valid."}
          </Callout>
          <dl className="flex flex-col gap-2 text-[14px]">
            <Row label="Invoice no." value={<span className="font-mono">{v.docNo}</span>} />
            <Row label="Date" value={formatDate(v.docDate)} />
            <Row label="Total" value={<span className="font-mono">{formatMoney(v.net)}</span>} />
            <Row label="Status" value={<Badge tint={v.status === "POSTED" ? "green" : "red"}>{v.status === "POSTED" ? "Valid" : "Cancelled"}</Badge>} />
            <Row label="Shop" value={v.branchName} />
            <Row label="Business" value={v.companyName} />
          </dl>
        </div>
      )}
    </AuthShell>
  );
}

function Row({ label, value }: { label: string; value: React.ReactNode }) {
  return (
    <div className="flex justify-between gap-4 border-b border-line pb-2">
      <dt className="text-ink-3">{label}</dt>
      <dd className="text-right text-ink">{value}</dd>
    </div>
  );
}
