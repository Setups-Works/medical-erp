"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useState } from "react";
import { isApiError, type SalesPrintCopy } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, PageHeader, Segmented, Skeleton } from "@marunthagam/ui";
import { formatStamp } from "@/features/purchase/utils";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { usePermissions } from "@/hooks/usePermissions";
import { usePrintLogo } from "@/features/printDesigner/queries";
import { usePrintInvoice, usePrintView } from "../queries";
import { printBill } from "../desktopPrint";
import { PAPER_PAGE, PRINT_PERMISSION } from "../printUtils";
import { SALES_INVOICES_HREF, isInvoiceNotFound, salesInvoiceErrorMessage, salesInvoiceHref } from "../utils";
import { InvoiceSheet } from "./InvoiceSheet";
import { ShareBillButton } from "./ShareBillButton";

/**
 * Bill reprint (/sales/invoices/[id]/print; POS-10 print layouts, POS-25 verification QR, POS-27 duplicate marking),
 * served at /sales/invoices/print?id= because the static export can't pre-render ids (ADR-0003). Pick one of the
 * business's print layouts, see the bill exactly as it will print, then Print: the API records the copy (copy 1 is the
 * original, later ones say "Duplicate copy" with their number, who and when) and the browser prints only the bill. A
 * retried click never counts a second reprint (Idempotency-Key). Needs sales.invoice.print; the API checks every call.
 * Esc goes back to the invoice.
 */
export function InvoicePrintScreen() {
  const id = useSearchParams().get("id") ?? "";
  const router = useRouter();
  const permissions = usePermissions();
  const canPrint = permissions.has(PRINT_PERMISSION);
  const view = usePrintView(id, canPrint || permissions.isPending);
  const print = usePrintInvoice(id);
  const idem = useIdempotencyKey();
  const [chosen, setChosen] = useState<string | null>(null);
  const [printed, setPrinted] = useState<{ copy: SalesPrintCopy; token: string } | null>(null);
  const [failure, setFailure] = useState<string | null>(null);
  const denied = (!permissions.isPending && !permissions.isError && !canPrint) || (view.isError && isApiError(view.error) && view.error.status === 403);
  const data = view.data;
  const template = chosen ?? data?.suggestedTemplate ?? data?.templates?.[0]?.code ?? "A4";
  // The business's print design (DOC-05): the logo and one sheet per copy, each saying what the design says.
  const design = data?.design;
  const logo = usePrintLogo(design?.docType ?? "SALES_INVOICE", design?.hasLogo ?? false, design?.version ?? 0);
  const copyLabels: (string | null)[] = design && (design.copies ?? 1) > 1 ? (design.copyLabels ?? []) : [null];

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape" && !e.defaultPrevented) router.push(id ? salesInvoiceHref(id) : SALES_INVOICES_HREF);
    };
    const done = () => document.body.removeAttribute("data-print-invoice");
    window.addEventListener("keydown", onKey);
    window.addEventListener("afterprint", done);
    return () => {
      window.removeEventListener("keydown", onKey);
      window.removeEventListener("afterprint", done);
      done();
    };
  }, [router, id]);

  const next = data?.nextCopyNo ?? 1;
  // What is on screen before printing: the copy that the next Print will make. After printing: the copy the API made.
  const shown: SalesPrintCopy | null = printed ? printed.copy : next > 1 ? { copyNo: next, duplicate: true, template, printedByName: "you", printedAt: new Date().toISOString() } : null;
  const token = printed?.token ?? data?.verifyToken ?? null;

  const doPrint = async () => {
    setFailure(null);
    try {
      const result = await print.mutateAsync({ template, idempotencyKey: idem.get() });
      idem.reset();
      if (!result.copy || !result.verifyToken) return;
      setPrinted({ copy: result.copy, token: result.verifyToken });
      // Let the marking and the QR reach the page before the browser takes its snapshot.
      requestAnimationFrame(() =>
        requestAnimationFrame(() => {
          // The value picks the paper size in globals.css.
          document.body.setAttribute("data-print-invoice", data?.trade && template === "A4" ? "trade" : (PAPER_PAGE[template] ?? "a4"));
          void printBill().finally(() => document.body.removeAttribute("data-print-invoice"));
        }),
      );
    } catch (e) {
      idem.reset();
      setFailure(salesInvoiceErrorMessage(e, "Couldn't record the print. Try again."));
    }
  };

  const eyebrow = (
    <>
      Sales /{" "}
      <Link href={SALES_INVOICES_HREF} className="hover:text-ink">
        Sales invoices
      </Link>
      {id && (
        <>
          {" "}
          /{" "}
          <Link href={salesInvoiceHref(id)} className="hover:text-ink" data-testid="print-back">
            {data?.invoice?.docNo ?? "Invoice"}
          </Link>
        </>
      )}
    </>
  );

  if (denied) {
    return (
      <div className="flex flex-col gap-4">
        <PageHeader eyebrow={eyebrow} title="Print invoice" />
        <Callout tone="critical" data-testid="print-denied">You don&rsquo;t have permission to print invoices. Ask the owner to give you the print permission.</Callout>
      </div>
    );
  }
  if (!id || (view.isError && isInvoiceNotFound(view.error))) {
    return (
      <div className="flex flex-col gap-4">
        <PageHeader eyebrow={eyebrow} title="Print invoice" />
        <Callout tone="critical" data-testid="print-missing">This invoice doesn&rsquo;t exist. Open it again from the list.</Callout>
      </div>
    );
  }

  return (
    <div className="flex flex-col gap-5" data-testid="print-screen">
      <div className="print-controls flex flex-col gap-5">
        <PageHeader
          eyebrow={eyebrow}
          title={<span data-testid="print-title">Print {data?.invoice?.docNo ?? "invoice"}</span>}
          description="Choose a layout, check the bill, then print. Every print is recorded."
          className="mb-0"
        />
        {view.isError ? (
          <Callout tone="critical" data-testid="print-error">
            {salesInvoiceErrorMessage(view.error, "Couldn't load the invoice to print.")}{" "}
            <Button variant="ghost" size="sm" onClick={() => view.refetch()}>
              Try again
            </Button>
          </Callout>
        ) : view.isPending || !data ? (
          <div className="flex flex-col gap-3" aria-busy="true">
            <Skeleton className="h-24" />
            <Skeleton className="h-64" />
          </div>
        ) : (
          <Card className="flex flex-col gap-4 p-4">
            <div className="flex flex-wrap items-end gap-4">
              <div className="flex flex-col gap-1.5">
                <span className="text-[12.5px] font-medium text-ink-2" id="layout-label">
                  Layout
                </span>
                <Segmented
                  aria-labelledby="layout-label"
                  value={template}
                  onValueChange={(v) => {
                    setChosen(v);
                    setPrinted(null);
                  }}
                  options={(data.templates ?? []).map((t) => ({ value: t.code ?? "", label: t.name ?? t.code ?? "" }))}
                />
              </div>
              <Button onClick={doPrint} disabled={print.isPending} data-testid="print-button">
                {print.isPending ? "Recording…" : next > 1 ? `Print duplicate copy ${next}` : "Print"}
              </Button>
              <ShareBillButton invoiceId={id} />
            </div>
            {failure && <Callout tone="critical" data-testid="print-failure">{failure}</Callout>}
            <p className="text-[13px] text-ink-2" data-testid="print-status">
              {printed
                ? printed.copy.duplicate
                  ? `Printed as duplicate copy ${printed.copy.copyNo}.`
                  : "Printed as the original."
                : data.printCount === 0
                  ? "Not printed yet. The first print is the original."
                  : `Printed ${data.printCount} ${data.printCount === 1 ? "time" : "times"}. The next print says Duplicate copy ${next}.`}
            </p>
            {(data.history ?? []).length > 0 && (
              <ul className="flex flex-col gap-1 text-[12.5px] text-ink-3" aria-label="Print history" data-testid="print-history">
                {(data.history ?? []).map((h) => (
                  <li key={h.copyNo} className="flex flex-wrap items-center gap-2">
                    <Badge tint={h.duplicate ? "amber" : "green"}>{h.duplicate ? `Duplicate ${h.copyNo}` : "Original"}</Badge>
                    <span>
                      {h.printedByName ?? "Staff"} · {formatStamp(h.printedAt)}
                    </span>
                  </li>
                ))}
              </ul>
            )}
          </Card>
        )}
      </div>
      {data && (
        <div className="overflow-x-auto" data-testid="print-preview">
          <div className="invoice-print inline-block min-w-full">
            {copyLabels.map((label, i) => (
              <div key={label ?? "single"} className={i > 0 ? "mt-6 break-before-page" : ""}>
                <InvoiceSheet view={data} template={template} copy={shown} token={token} logoUrl={logo.data ?? null} copyLabel={label} />
              </div>
            ))}
          </div>
        </div>
      )}
    </div>
  );
}
