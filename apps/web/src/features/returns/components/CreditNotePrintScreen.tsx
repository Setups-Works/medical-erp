"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useState } from "react";
import { isApiError, type CreditNotePrintCopy } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, PageHeader, Skeleton } from "@marunthagam/ui";
import { formatStamp } from "@/features/purchase/utils";
import { printBill } from "@/features/sales/desktopPrint";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { usePermissions } from "@/hooks/usePermissions";
import { useCreditNotePrint, usePrintCreditNote } from "../salesCreditNoteQueries";
import { CREDIT_NOTE_PRINT_PERMISSION, SALES_CREDIT_NOTES_HREF, isCreditNoteNotFound, salesCreditNoteErrorMessage } from "../salesCreditNoteUtils";
import { CreditNoteSheet } from "./CreditNoteSheet";

/**
 * Print a posted credit note (/sales/credit-notes/print?id=, RET-02): see the A4 paper, then Print. The API records the copy
 * first (copy 1 is the original, later ones say "Duplicate copy") and only then does the browser print. A retried click
 * never counts a second copy (Idempotency-Key). Needs returns.creditnote.print. Esc goes back to the list.
 */
export function CreditNotePrintScreen() {
  const id = useSearchParams().get("id") ?? "";
  const router = useRouter();
  const permissions = usePermissions();
  const canPrint = permissions.has(CREDIT_NOTE_PRINT_PERMISSION);
  const view = useCreditNotePrint(id, canPrint || permissions.isPending);
  const print = usePrintCreditNote(id);
  const idem = useIdempotencyKey();
  const [printed, setPrinted] = useState<CreditNotePrintCopy | null>(null);
  const [failure, setFailure] = useState<string | null>(null);
  const denied = (!permissions.isPending && !permissions.isError && !canPrint) || (view.isError && isApiError(view.error) && view.error.status === 403);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape" && !e.defaultPrevented) router.push(SALES_CREDIT_NOTES_HREF);
    };
    window.addEventListener("keydown", onKey);
    return () => {
      window.removeEventListener("keydown", onKey);
      document.body.removeAttribute("data-print-invoice");
    };
  }, [router]);

  const data = view.data;
  const next = data?.nextCopyNo ?? 1;
  // Before printing: the copy the next Print will make. After printing: the copy the API made.
  const shown: CreditNotePrintCopy | null = printed ?? (next > 1 ? { copyNo: next, duplicate: true, printedByName: "you", printedAt: new Date().toISOString() } : null);

  const doPrint = async () => {
    setFailure(null);
    try {
      const result = await print.mutateAsync(idem.get());
      idem.reset();
      if (!result.copy) return;
      setPrinted(result.copy);
      // Let the duplicate marking reach the page before the browser takes its snapshot.
      requestAnimationFrame(() =>
        requestAnimationFrame(() => {
          document.body.setAttribute("data-print-invoice", "a4");
          void printBill().finally(() => document.body.removeAttribute("data-print-invoice"));
        }),
      );
    } catch (e) {
      // The key is kept: trying again after a lost answer returns the copy already recorded.
      setFailure(salesCreditNoteErrorMessage(e, "Couldn't record the print. Try again."));
    }
  };

  const eyebrow = (
    <>
      Sales /{" "}
      <Link href={SALES_CREDIT_NOTES_HREF} className="hover:text-ink">
        Credit notes
      </Link>
    </>
  );
  if (denied || !id || (view.isError && isCreditNoteNotFound(view.error))) {
    return (
      <div className="flex flex-col gap-4">
        <PageHeader eyebrow={eyebrow} title="Print credit note" />
        {denied ? (
          <Callout tone="critical" data-testid="scn-print-denied">You don&rsquo;t have permission to print credit notes. Ask the owner to give you the print permission.</Callout>
        ) : (
          <Callout tone="critical" data-testid="scn-print-missing">This credit note doesn&rsquo;t exist. Open it again from the list.</Callout>
        )}
      </div>
    );
  }
  return (
    <div className="flex flex-col gap-5" data-testid="scn-print-screen">
      <div className="print-controls flex flex-col gap-5">
        <PageHeader eyebrow={eyebrow} title={`Print ${data?.note?.creditNoteNo ?? "credit note"}`} description="Check the credit note, then print. Every print is recorded." className="mb-0" />
        {view.isError ? (
          <Callout tone="critical" data-testid="scn-print-error">
            {salesCreditNoteErrorMessage(view.error, "Couldn't load the credit note to print.")}{" "}
            <Button variant="ghost" size="sm" onClick={() => void view.refetch()}>
              Try again
            </Button>
          </Callout>
        ) : !data ? (
          <Skeleton className="h-64" />
        ) : (
          <Card className="flex flex-col gap-4 p-4">
            <Button className="self-start" onClick={() => void doPrint()} disabled={print.isPending} data-testid="scn-print-button">
              {print.isPending ? "Recording…" : next > 1 ? `Print duplicate copy ${next}` : "Print"}
            </Button>
            {failure && <Callout tone="critical">{failure}</Callout>}
            <p className="text-[13px] text-ink-2" data-testid="scn-print-status" aria-live="polite">
              {printed
                ? printed.duplicate
                  ? `Printed as duplicate copy ${printed.copyNo}.`
                  : "Printed as the original."
                : data.printCount
                  ? `Printed ${data.printCount} ${data.printCount === 1 ? "time" : "times"}. The next print says Duplicate copy ${next}.`
                  : "Not printed yet. The first print is the original."}
            </p>
            {(data.history ?? []).length > 0 && (
              <ul className="flex flex-col gap-1 text-[12.5px] text-ink-3" aria-label="Print history">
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
        <div className="overflow-x-auto">
          <div className="invoice-print inline-block min-w-full">
            <CreditNoteSheet view={data} copy={shown} />
          </div>
        </div>
      )}
    </div>
  );
}
