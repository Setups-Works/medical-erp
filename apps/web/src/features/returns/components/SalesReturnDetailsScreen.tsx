"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useState } from "react";
import { toast } from "sonner";
import { d } from "@meno/billing-engine";
import { isApiError, type SalesReturnDetail, type SalesReturnLine } from "@meno/api-client";
import { Badge, Button, Callout, Card, PageHeader, Skeleton, Table, TBody, Td, Th, THead, Tr, formatDate, formatMoney, Field, Select } from "@meno/ui";
import { useMediaQuery } from "@/hooks/useMediaQuery";
import { usePermissions } from "@/hooks/usePermissions";
import { usePostSalesReturn, useSalesReturn, useSalesReturnOptions } from "../salesReturnQueries";
import { NOT_BUILT_YET, SALES_RETURNS_HREF, SALES_RETURN_PERMISSION, customerLabel, plainNumber, restockMark, salesReturnErrorMessage } from "../salesReturnUtils";
import { returnStatus } from "../utils";

const NOT_BUILT_ACTIONS = ["Print", "Cancel return"];

/**
 * Sales return details (/sales/returns/[id], RET-01 "Return history"), served at /sales/returns/detail?id= because the static
 * export can't pre-render ids (ADR-0003). Read only: the return's header (number, date, status, branch, customer or walk-in,
 * reason, notes, the invoice it goes against as plain text, there is no invoice page yet), every line with a mark of whether
 * it goes back to stock, the totals and, for a cancelled return, why. A draft can be posted here (returns.sales.manage):
 * saleable stock goes back and the credit note is raised. Printing and cancelling are not built. Needs returns.sales.view;
 * the API checks every call. Esc goes back to the list.
 */
export function SalesReturnDetailsScreen() {
  const id = useSearchParams().get("id") ?? "";
  const router = useRouter();
  const permissions = usePermissions();
  const canView = permissions.has(SALES_RETURN_PERMISSION);
  const ret = useSalesReturn(id || null);
  const denied = (!permissions.isPending && !permissions.isError && !canView) || (ret.isError && isApiError(ret.error) && ret.error.status === 403);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape" && !e.defaultPrevented) router.push(SALES_RETURNS_HREF);
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [router]);

  const r = ret.data;
  const status = returnStatus(r?.status);
  const header = (
    <PageHeader
      eyebrow={
        <>
          Sales /{" "}
          <Link href={SALES_RETURNS_HREF} className="hover:text-ink" data-testid="sr-back">
            Sales returns
          </Link>
        </>
      }
      title={
        <span className="inline-flex flex-wrap items-center gap-2">
          <span data-testid="sr-title">{r?.returnNo ?? "Sales return"}</span>
          {r && <Badge tint={status.tint}>{status.label}</Badge>}
        </span>
      }
      description={r ? `Goods brought back by ${customerLabel(r.customerName)}.` : "What came back, and where the return stands."}
      className="mb-0"
    />
  );

  if (denied) {
    return (
      <div className="flex flex-col gap-4" data-testid="sr-denied">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to see sales returns. Ask the business owner if you need it.</Callout>
      </div>
    );
  }
  if (!id) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">
          Pick a return from the <Link href={SALES_RETURNS_HREF} className="underline">list</Link> to see its details.
        </Callout>
      </div>
    );
  }
  if (ret.isError) {
    const notFound = isApiError(ret.error) && (ret.error.status === 404 || ret.error.status === 400);
    return (
      <div className="flex flex-col gap-4" data-testid={notFound ? "sr-not-found" : "sr-error"}>
        {header}
        <Callout
          tone="critical"
          action={
            notFound ? (
              <Link href={SALES_RETURNS_HREF} className="inline-flex h-8 items-center rounded-ctl border border-line px-3 text-[13px] font-medium text-ink hover:bg-hover pointer-coarse:h-10">
                Back to sales returns
              </Link>
            ) : (
              <Button variant="outline" size="sm" onClick={() => void ret.refetch()}>
                Try again
              </Button>
            )
          }
        >
          {notFound ? "This return wasn't found. It may have been removed, or the link is wrong." : salesReturnErrorMessage(ret.error, "Couldn't open this return.")}
        </Callout>
      </div>
    );
  }
  if (ret.isPending || !r) {
    return (
      <div className="flex flex-col gap-4" aria-busy="true" aria-label="Loading">
        {header}
        <Skeleton className="h-48" />
        <Skeleton className="h-32" />
      </div>
    );
  }

  return (
    <div className="flex flex-col gap-6" data-testid="sr-details">
      {header}
      {r.status === "CANCELLED" && (
        <div data-testid="sr-cancelled">
          <Callout tone="warning">
            This return was cancelled{r.cancelledAt ? ` on ${formatDate(r.cancelledAt)}` : ""}.{r.cancelReason ? ` Reason: ${r.cancelReason}` : ""}
          </Callout>
        </div>
      )}
      <Summary ret={r} />
      <Lines ret={r} />
      <Totals ret={r} />
      {r.status === "DRAFT" && permissions.has("returns.sales.manage") && <PostReturn key={r.id} ret={r} />}
      <NotBuilt />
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

function Summary({ ret: r }: { ret: SalesReturnDetail }) {
  return (
    <Card className="flex flex-col gap-4">
      <h2 className="text-[13.5px] font-medium text-ink">Return</h2>
      <dl className="grid gap-x-6 gap-y-4 sm:grid-cols-2" data-testid="sr-summary">
        <Fact label="Return number">
          <span className="font-mono">{r.returnNo}</span>
        </Fact>
        <Fact label="Return date">{formatDate(r.returnDate)}</Fact>
        <Fact label="Customer">
          <span data-testid="sr-customer">{customerLabel(r.customerName)}</span>
        </Fact>
        <Fact label="Branch">{r.branchName}</Fact>
        <Fact label="Reason">{r.reasonLabel}</Fact>
        <Fact label="Against invoice">
          {r.invoice ? (
            <span data-testid="sr-invoice">
              <span className="font-mono">{r.invoice.docNo}</span>
              {r.invoice.docDate ? <span className="ml-2 text-ink-3">{formatDate(r.invoice.docDate)}</span> : null}
            </span>
          ) : (
            "None"
          )}
        </Fact>
        {r.postedAt && <Fact label="Posted">{formatDate(r.postedAt)}</Fact>}
        {r.creditNoteNo && (
          <Fact label="Credit note">
            <span className="font-mono" data-testid="sr-credit-note">
              {r.creditNoteNo}
            </span>
          </Fact>
        )}
        {r.notes && (
          <div className="min-w-0 sm:col-span-2">
            <dt className="text-[12px] text-ink-3">Notes</dt>
            <dd className="mt-0.5 break-words whitespace-pre-wrap text-[13.5px] text-ink" data-testid="sr-notes">
              {r.notes}
            </dd>
          </div>
        )}
      </dl>
    </Card>
  );
}

function Batch({ line }: { line: SalesReturnLine }) {
  return line.batchNo ? <span className="font-mono text-[12.5px]">{line.batchNo}</span> : <span className="text-ink-4">No batch</span>;
}

function Lines({ ret: r }: { ret: SalesReturnDetail }) {
  const wide = useMediaQuery("(min-width: 768px)");
  const lines = r.lines ?? [];
  return (
    <section className="flex flex-col gap-3" aria-labelledby="sr-lines-title">
      <h2 id="sr-lines-title" className="text-[13.5px] font-medium text-ink">
        Medicines ({lines.length})
      </h2>
      {wide ? (
        <Table aria-label="Return lines" data-testid="sr-lines">
          <THead>
            <tr>
              <Th numeric>No.</Th>
              <Th>Medicine</Th>
              <Th>Batch</Th>
              <Th numeric>Qty</Th>
              <Th numeric>Rate</Th>
              <Th numeric>GST %</Th>
              <Th numeric>Taxable</Th>
              <Th numeric>Total</Th>
              <Th>Back in stock</Th>
            </tr>
          </THead>
          <TBody>
            {lines.map((l) => (
              <Tr key={l.lineNo} data-testid="sr-line">
                <Td numeric>{l.lineNo}</Td>
                <Td>{l.itemName}</Td>
                <Td>
                  <Batch line={l} />
                </Td>
                <Td numeric>{plainNumber(l.qty)}</Td>
                <Td numeric>{formatMoney(l.rate)}</Td>
                <Td numeric>{plainNumber(l.gstRate)}</Td>
                <Td numeric>{formatMoney(l.taxable)}</Td>
                <Td numeric>{formatMoney(l.lineTotal)}</Td>
                <Td>
                  <span data-testid="sr-restock">{restockMark(l.restockState)}</span>
                </Td>
              </Tr>
            ))}
          </TBody>
        </Table>
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="sr-lines">
          {lines.map((l) => (
            <li key={l.lineNo} className="flex flex-col gap-1 px-4 py-3" data-testid="sr-line">
              <span className="text-[13.5px] break-words text-ink">
                {l.lineNo}. {l.itemName}
              </span>
              <span className="text-[12.5px] text-ink-3">
                Batch <Batch line={l} />
              </span>
              <span className="flex flex-wrap items-baseline justify-between gap-x-3 text-[12.5px] text-ink-3">
                <span className="font-mono tabular-nums">
                  {plainNumber(l.qty)} x {formatMoney(l.rate)} · GST {plainNumber(l.gstRate)}%
                </span>
                <span className="font-mono text-[13px] text-ink tabular-nums">{formatMoney(l.lineTotal)}</span>
              </span>
              <span className="text-[12.5px] text-ink-3">
                Taxable <span className="font-mono tabular-nums">{formatMoney(l.taxable)}</span>
              </span>
              <span className="text-[12.5px] text-ink-2" data-testid="sr-restock">
                {restockMark(l.restockState)}
              </span>
            </li>
          ))}
        </ul>
      )}
      <p className="text-[12.5px] text-ink-3" data-testid="sr-restock-note">
        {r.status === "POSTED" ? "Posted: lines marked saleable went back to stock." : "Stock goes back only for lines marked saleable, and only when the return is posted."}
      </p>
    </section>
  );
}

/** A tax line shows only when the return has some of it (a local sale has CGST and SGST, an outstation one IGST). */
function Totals({ ret: r }: { ret: SalesReturnDetail }) {
  const rows: [string, string | undefined, string][] = [
    ["CGST", r.cgstTotal, "cgst"],
    ["SGST", r.sgstTotal, "sgst"],
    ["IGST", r.igstTotal, "igst"],
    ["Cess", r.cessTotal, "cess"],
  ];
  return (
    <Card className="ml-auto flex w-full flex-col gap-2 sm:max-w-sm">
      <h2 className="text-[13.5px] font-medium text-ink">Totals</h2>
      <dl className="grid grid-cols-[1fr_auto] gap-x-6 gap-y-1 text-[13.5px]" data-testid="sr-totals">
        <dt className="text-ink-3">Taxable value</dt>
        <dd className="text-right font-mono tabular-nums">{formatMoney(r.taxableTotal)}</dd>
        {rows
          .filter(([, v]) => v && !d(v).isZero())
          .map(([label, v, key]) => (
            <Row key={key} label={label} value={v} testid={`sr-total-${key}`} />
          ))}
        <dt className="text-ink-3">Round off</dt>
        <dd className="text-right font-mono tabular-nums">{formatMoney(r.roundOff)}</dd>
        <dt className="font-medium text-ink">Net</dt>
        <dd className="text-right font-mono font-medium tabular-nums text-ink" data-testid="sr-net">
          {formatMoney(r.net)}
        </dd>
      </dl>
    </Card>
  );
}

function Row({ label, value, testid }: { label: string; value?: string; testid: string }) {
  return (
    <>
      <dt className="text-ink-3">{label}</dt>
      <dd className="text-right font-mono tabular-nums" data-testid={testid}>
        {formatMoney(value)}
      </dd>
    </>
  );
}

/** Post the draft: how the customer is settled, then one confirmation, because a posted return can't be changed. */
function PostReturn({ ret: r }: { ret: SalesReturnDetail }) {
  const options = useSalesReturnOptions();
  const post = usePostSalesReturn();
  const [settleMode, setSettleMode] = useState("");
  const [asking, setAsking] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [key] = useState(() => crypto.randomUUID());
  // A walk-in bill has no account, so the money can only go back.
  const modes = (options.data?.settleModes ?? []).filter((m) => r.partyId || m.code === "REFUND");
  const pending = (r.lines ?? []).some((l) => l.restockState === "PENDING");
  const chosen = settleMode || (modes.length === 1 ? (modes[0]?.code ?? "") : "");
  const submit = async () => {
    setError(null);
    try {
      const posted = await post.mutateAsync({ id: r.id ?? "", version: r.version ?? 0, settleMode: chosen, idempotencyKey: key });
      toast.success(`Return posted. Credit note ${posted.creditNoteNo ?? ""} raised.`);
    } catch (e) {
      setAsking(false);
      setError(salesReturnErrorMessage(e, "Couldn't post the return. Try again."));
    }
  };
  return (
    <Card className="flex flex-col items-start gap-3" data-testid="sr-post">
      <h2 className="text-[13.5px] font-medium text-ink">Post this return</h2>
      {pending && (
        <p className="text-[12.5px] text-ink-3" data-testid="sr-post-pending">
          Some lines aren&rsquo;t marked saleable or not saleable. <Link href="/returns/inspection/" className="text-ink underline">Inspect them</Link> before posting.
        </p>
      )}
      <Field label="Settle the customer by" required className="w-full sm:max-w-xs">
        <Select value={chosen || undefined} onValueChange={setSettleMode} options={modes.map((m) => ({ value: m.code ?? "", label: m.label ?? "" }))} placeholder="Choose" />
      </Field>
      {error && (
        <div role="alert" data-testid="sr-post-error">
          <Callout tone="critical">{error}</Callout>
        </div>
      )}
      {asking ? (
        <>
          <p className="text-[13px] text-ink">Saleable stock goes back and a credit note is raised. This can&rsquo;t be undone.</p>
          <div className="flex gap-2">
            <Button size="sm" onClick={() => void submit()} disabled={post.isPending} data-testid="sr-post-confirm">
              Post now
            </Button>
            <Button size="sm" variant="outline" onClick={() => setAsking(false)} disabled={post.isPending}>
              Not yet
            </Button>
          </div>
        </>
      ) : (
        <Button size="sm" onClick={() => setAsking(true)} disabled={!chosen} data-testid="sr-post-start">
          Post return
        </Button>
      )}
    </Card>
  );
}

/** The detail carries no list of actions, so there is no API reason to quote: a plain note, and the buttons stay disabled. */
function NotBuilt() {
  return (
    <section className="flex flex-col gap-2" aria-label={NOT_BUILT_YET} data-testid="sr-not-built">
      <h2 className="text-[13.5px] font-medium text-ink">{NOT_BUILT_YET}</h2>
      <div className="flex flex-wrap gap-2">
        {NOT_BUILT_ACTIONS.map((label) => (
          <Button key={label} variant="outline" disabled title={NOT_BUILT_YET} data-testid={`sr-action-${label.toLowerCase().replaceAll(" ", "-")}`}>
            {label}
          </Button>
        ))}
      </div>
      <p className="text-[12.5px] text-ink-3">Printing and cancelling a sales return are not built yet.</p>
      <Link href={SALES_RETURNS_HREF} className="text-[13px] text-ink underline" data-testid="sr-back-bottom">
        Back to sales returns
      </Link>
    </section>
  );
}
