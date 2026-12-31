"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect } from "react";
import { isApiError, type SalesInvoiceDetail, type SalesInvoiceDetailLine } from "@marunthagam/api-client";
import { Button, Callout, Card, PageHeader, Skeleton, Table, TBody, Td, Th, THead, Tr, formatDate, formatMoney, StatusText } from "@marunthagam/ui";
import { formatQty } from "@/features/inventory/utils";
import { formatStamp } from "@/features/purchase/utils";
import { useMediaQuery } from "@/hooks/useMediaQuery";
import { usePermissions } from "@/hooks/usePermissions";
import { withFreeGoods } from "../freeGoods";
import { useSalesInvoice } from "../queries";
import { PRINT_PERMISSION, printHref } from "../printUtils";
import { SALES_INVOICES_HREF, SALES_INVOICE_PERMISSION, actionLabel, customerLabel, hasAmount, isInvoiceNotFound, salesInvoiceErrorMessage, salesInvoiceStatus } from "../utils";
import { SALES_RETURN_MANAGE_PERMISSION, returnHref } from "@/features/returns/salesReturnUtils";
import { ShareBillButton } from "./ShareBillButton";
import { WhatsAppConsent } from "@/features/party/components/WhatsAppConsent";

/**
 * Sales invoice details (/sales/invoices/[id], POS-20 second half, POS-11 share), served at /sales/invoices/detail?id=
 * because the static export can't pre-render ids (ADR-0003). Shows the header, the customer (a walk-in reads "Walk-in
 * customer"), the lines exactly as sold, the totals (GST rows only when they are not zero) and, for a cancelled invoice,
 * the reason. Reprint opens the print page (/sales/invoices/print?id=, POS-10 / POS-25 / POS-27). Share on WhatsApp, Share by SMS and
 * Cancel invoice are disabled and say "Not built yet" with the API's reason: the WhatsApp / SMS providers and credit notes do not exist. Read only; needs sales.invoice.view,
 * the API checks every call. Money is printed from the API's decimal text, no money maths. Esc goes back to the list.
 */
export function SalesInvoiceDetailsScreen() {
  const id = useSearchParams().get("id") ?? "";
  const router = useRouter();
  const permissions = usePermissions();
  const canView = permissions.has(SALES_INVOICE_PERMISSION);
  const invoice = useSalesInvoice(id && (canView || permissions.isPending) ? id : null);
  const denied = (!permissions.isPending && !permissions.isError && !canView) || (invoice.isError && isApiError(invoice.error) && invoice.error.status === 403);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape" && !e.defaultPrevented) router.push(SALES_INVOICES_HREF);
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [router]);

  const inv = invoice.data;
  const status = salesInvoiceStatus(inv?.status);
  const header = (
    <PageHeader
      eyebrow={
        <>
          Sales /{" "}
          <Link href={SALES_INVOICES_HREF} className="hover:text-ink" data-testid="si-back">
            Sales invoices
          </Link>
        </>
      }
      title={
        <span className="inline-flex flex-wrap items-center gap-2">
          <span data-testid="si-title">{inv?.docNo ?? "Sales invoice"}</span>
          {inv && <StatusText tint={status.tint}>{status.label}</StatusText>}
        </span>
      }
      description={inv ? `Invoice to ${customerLabel(inv.customer?.name)}.` : "The bill as it was made, line by line."}
      className="mb-0"
    />
  );

  if (denied) {
    return (
      <div className="flex flex-col gap-4" data-testid="si-denied">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to see sales invoices. Ask the business owner if you need it.</Callout>
      </div>
    );
  }
  if (!id) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">
          Pick an invoice from the <Link href={SALES_INVOICES_HREF} className="underline">list</Link> to see its details.
        </Callout>
      </div>
    );
  }
  if (invoice.isError) {
    const notFound = isInvoiceNotFound(invoice.error);
    return (
      <div className="flex flex-col gap-4" data-testid={notFound ? "si-not-found" : "si-load-error"}>
        {header}
        <Callout
          tone="critical"
          action={
            notFound ? (
              <Link href={SALES_INVOICES_HREF} className="inline-flex h-8 items-center rounded-ctl border border-line px-3 text-[13px] font-medium text-ink hover:bg-hover pointer-coarse:h-10">
                Back to sales invoices
              </Link>
            ) : (
              <Button variant="outline" size="sm" onClick={() => void invoice.refetch()}>
                Try again
              </Button>
            )
          }
        >
          {notFound ? "This invoice wasn’t found. It may not exist, or the link is wrong." : salesInvoiceErrorMessage(invoice.error, "Couldn't load this invoice.")}
        </Callout>
      </div>
    );
  }
  if (invoice.isPending || !inv) {
    return (
      <div className="flex flex-col gap-4" aria-busy="true" aria-label="Loading">
        {header}
        <Skeleton className="h-40" />
        <Skeleton className="h-48" />
      </div>
    );
  }

  const read = withFreeGoods(inv);
  return (
    <div className="flex flex-col gap-6" data-testid="si-details">
      {header}
      {inv.status === "CANCELLED" && (
        <div data-testid="si-cancelled">
          <Callout tone="warning">
            This invoice was cancelled{inv.cancelledAt ? ` on ${formatStamp(inv.cancelledAt)}` : ""}.{inv.cancelReason ? ` Reason: ${inv.cancelReason}` : ""}
          </Callout>
        </div>
      )}
      <Summary invoice={inv} />
      <Lines lines={read.lines ?? []} />
      <Totals invoice={read} />
      <Actions invoice={inv} />
    </div>
  );
}

function Fact({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <div className="min-w-0">
      <dt className="text-[12px] text-ink-3">{label}</dt>
      <dd className="mt-0.5 break-words text-[13.5px] text-ink">{children || <span className="text-ink-4">—</span>}</dd>
    </div>
  );
}

function Summary({ invoice: inv }: { invoice: SalesInvoiceDetail }) {
  const named = Boolean(inv.customer?.name?.trim());
  return (
    <Card className="flex flex-col gap-4">
      <h2 className="text-[13.5px] font-medium text-ink">Invoice</h2>
      <dl className="grid gap-x-6 gap-y-4 sm:grid-cols-2" data-testid="si-summary">
        <Fact label="Invoice date">{formatDate(inv.docDate)}</Fact>
        <Fact label="Branch">{inv.branchName}</Fact>
        <Fact label="Customer">
          <span data-testid="si-customer" className={named ? undefined : "text-ink-3"}>
            {customerLabel(inv.customer?.name)}
          </span>
          {inv.customer?.gstin && <span className="ml-2 font-mono text-[12px] text-ink-3">{inv.customer.gstin}</span>}
        </Fact>
        <Fact label="Sale type">{inv.saleType === "WHOLESALE" ? "Wholesale" : inv.saleType === "RETAIL" ? "Retail" : (inv.saleType ?? "")}</Fact>
        {inv.companyName && <Fact label="Company">{inv.companyName}</Fact>}
        {inv.paymentMode && <Fact label="Payment">{inv.paymentMode}</Fact>}
        {inv.printTemplate && <Fact label="Print template">{inv.printTemplate.replace("_", " ")}</Fact>}
        {inv.pharmacistName && (
          <Fact label="Pharmacist on duty">
            {inv.pharmacistName}{inv.pharmacistRegNo ? ` · ${inv.pharmacistRegNo}` : ""}{inv.pharmacistCouncilState ? ` · ${inv.pharmacistCouncilState}` : ""}
          </Fact>
        )}
        {inv.compositionScheme && <Fact label="GST type">Composition — bill of supply</Fact>}
        {inv.sellerDl && <Fact label="Seller drug licence">{inv.sellerDl}</Fact>}
        {inv.buyerDl && <Fact label="Buyer drug licence">{inv.buyerDl}</Fact>}
        <Fact label="Posted">{formatStamp(inv.postedAt)}</Fact>
        {inv.createdByName && <Fact label="Made by">{inv.createdByName}</Fact>}
      </dl>
    </Card>
  );
}

const unitsText = (l: SalesInvoiceDetailLine) => `${formatQty(l.qty)}${hasAmount(l.freeQty) ? ` + ${formatQty(l.freeQty)} free` : ""}`;
const taxText = (l: SalesInvoiceDetailLine) => `${formatQty(l.gstRate)}%`;

function Lines({ lines }: { lines: SalesInvoiceDetailLine[] }) {
  const wide = useMediaQuery("(min-width: 768px)");
  return (
    <section className="flex flex-col gap-3" aria-labelledby="si-lines-title">
      <h2 id="si-lines-title" className="text-[13.5px] font-medium text-ink">Medicines ({lines.length})</h2>
      {lines.length === 0 ? (
        <p className="text-[13.5px] text-ink-3" data-testid="si-no-lines">This invoice has no lines.</p>
      ) : wide ? (
        <Table aria-label="Invoice lines" data-testid="si-lines">
          <THead>
            <tr>
              <Th numeric>No.</Th>
              <Th>Medicine</Th>
              <Th>Batch</Th>
              <Th>Expiry</Th>
              <Th numeric>Qty</Th>
              <Th numeric>MRP</Th>
              <Th numeric>Rate</Th>
              <Th numeric>Discount</Th>
              <Th numeric>GST</Th>
              <Th numeric>Total</Th>
            </tr>
          </THead>
          <TBody>
            {lines.map((l, i) => (
              <Tr key={l.id ?? l.lineNo} data-testid="si-line">
                <Td numeric>{i + 1}</Td>
                <Td>{l.itemName}</Td>
                <Td>{l.batchNo ? <span className="font-mono text-[12.5px]">{l.batchNo}</span> : <span className="text-ink-4">—</span>}</Td>
                <Td>{l.expiryDate ? formatDate(l.expiryDate) : <span className="text-ink-4">—</span>}</Td>
                <Td numeric>{unitsText(l)}</Td>
                <Td numeric>{l.mrp ? formatMoney(l.mrp) : "—"}</Td>
                <Td numeric>{formatMoney(l.rate)}</Td>
                <Td numeric>{hasAmount(l.discount) ? formatMoney(l.discount) : "—"}</Td>
                <Td numeric>{taxText(l)}</Td>
                <Td numeric>{formatMoney(l.lineTotal)}</Td>
              </Tr>
            ))}
          </TBody>
        </Table>
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="si-lines">
          {lines.map((l, i) => (
            <li key={l.id ?? l.lineNo} className="flex flex-col gap-1 px-4 py-3" data-testid="si-line">
              <span className="text-[13.5px] text-ink">
                {i + 1}. {l.itemName}
              </span>
              <span className="text-[12.5px] text-ink-3">
                {[l.batchNo ? `Batch ${l.batchNo}` : null, l.expiryDate ? `Exp ${formatDate(l.expiryDate)}` : null].filter(Boolean).join(" · ") || "No batch"}
              </span>
              <span className="flex items-baseline justify-between gap-3 text-[12.5px] text-ink-3">
                <span className="font-mono tabular-nums">
                  {unitsText(l)} x {formatMoney(l.rate)}
                  {hasAmount(l.discount) ? ` − ${formatMoney(l.discount)}` : ""} · GST {taxText(l)}
                </span>
                <span className="font-mono text-[13px] text-ink tabular-nums">{formatMoney(l.lineTotal)}</span>
              </span>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}

function Totals({ invoice: inv }: { invoice: SalesInvoiceDetail }) {
  const t = inv.totals;
  const rows: { key: string; label: string; value: string | undefined; always: boolean }[] = [
    { key: "gross", label: "Gross amount", value: t?.gross, always: true },
    { key: "discount", label: "Discount", value: t?.discount, always: true },
    { key: "taxable", label: "Taxable value", value: t?.taxable, always: true },
    { key: "cgst", label: "CGST", value: t?.cgst, always: false },
    { key: "sgst", label: "SGST", value: t?.sgst, always: false },
    { key: "igst", label: "IGST", value: t?.igst, always: false },
    { key: "cess", label: "Cess", value: t?.cess, always: false },
    { key: "roundOff", label: "Round off", value: t?.roundOff, always: false },
    { key: "tcs", label: "TCS", value: inv.tcsAmount, always: false },
    { key: "tds", label: "TDS", value: inv.tdsAmount, always: false },
  ];
  return (
    <Card className="ml-auto flex w-full flex-col gap-3 sm:max-w-sm">
      <h2 className="text-[13.5px] font-medium text-ink">Totals</h2>
      <dl className="flex flex-col gap-2" data-testid="si-totals">
        {rows
          .filter((r) => r.always || hasAmount(r.value))
          .map((r) => (
            <div key={r.key} className="flex items-baseline justify-between gap-3 text-[13.5px]" data-testid={`si-total-${r.key}`}>
              <dt className="text-ink-3">{r.label}</dt>
              <dd className="font-mono text-ink tabular-nums">{formatMoney(r.value)}</dd>
            </div>
          ))}
        <div className="flex items-baseline justify-between gap-3 border-t border-line pt-2 text-[14.5px] font-medium" data-testid="si-total-net">
          <dt className="text-ink">Net amount</dt>
          <dd className="font-mono text-ink tabular-nums">{formatMoney(t?.net)}</dd>
        </div>
      </dl>
    </Card>
  );
}

function Actions({ invoice: inv }: { invoice: SalesInvoiceDetail }) {
  const router = useRouter();
  const permissions = usePermissions();
  const canPrint = permissions.has(PRINT_PERMISSION);
  const canReturn = permissions.has(SALES_RETURN_MANAGE_PERMISSION);
  return (
    <section className="flex flex-col gap-2" aria-label="Invoice actions" data-testid="si-actions">
      <h2 className="text-[13.5px] font-medium text-ink">Actions</h2>
      <ul className="flex flex-col gap-2">
        {(inv.actions ?? []).map((a) => (
          <li key={a.key} className="flex flex-wrap items-center gap-x-3 gap-y-1" data-testid={`si-action-${(a.key ?? "").toLowerCase()}`}>
            {(a.key === "SHARE_WHATSAPP" || a.key === "SHARE_SMS") && a.available && canPrint && inv.id ? (
              <>
                <ShareBillButton invoiceId={inv.id} channel={a.key === "SHARE_SMS" ? "sms" : "whatsapp"} />
                {a.key === "SHARE_WHATSAPP" && inv.customer?.partyId && <WhatsAppConsent partyId={inv.customer.partyId} onlyWhenMissing />}
              </>
            ) : (
              <Button
                variant="outline"
                size="sm"
                disabled={!a.available || (a.key !== "CANCEL" && !canPrint) || (a.key === "CANCEL" && !canReturn)}
                onClick={a.available && inv.id ? () => router.push(a.key === "CANCEL" ? returnHref(inv.id!) : printHref(inv.id!)) : undefined}
                data-testid={a.key === "REPRINT" ? "si-reprint" : undefined}
              >
                {actionLabel(a.key)}
              </Button>
            )}
            {a.key === "CANCEL" && a.available && <span className="text-[12.5px] text-ink-3">Raise a sales return for every line: posting it gives the credit note.</span>}
            {!a.available && (
              <span className="text-[12.5px] text-ink-3">
                {a.reason ?? ""}
              </span>
            )}
          </li>
        ))}
      </ul>
    </section>
  );
}
