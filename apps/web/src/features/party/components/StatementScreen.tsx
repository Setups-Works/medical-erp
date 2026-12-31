"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useState } from "react";
import { toast } from "sonner";
import { isApiError } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, DatePicker, Field, FilterBar, ReportPage, Skeleton, formatDate, formatInstantInZone } from "@marunthagam/ui";
import { customerLedgerFilter } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useCustomerLedger, useDownloadStatement, useSendStatement, useStatementChannels, useSupplierLedger } from "../queries";
import { balanceText, customerHref, customerLedgerHref, supplierHref, supplierLedgerHref } from "../utils";

const ZONE = "Asia/Kolkata";
const CHANNEL = { EMAIL: "Email", WHATSAPP: "WhatsApp" } as const;
const COPY = {
  customers: { title: "Customer statement", list: "/masters/customers/", noun: "customer", details: customerHref, ledger: customerLedgerHref, eyebrow: "Masters / Customers" },
  suppliers: { title: "Supplier statement", list: "/masters/suppliers/", noun: "supplier", details: supplierHref, ledger: supplierLedgerHref, eyebrow: "Masters / Suppliers" },
} as const;

/**
 * Account statement of one customer or supplier (/masters/customers/[id]/statement, PTY-13): pick a period, see what the
 * statement will say (the same figures as the Ledger), download it as a PDF, or send it by email (PDF attached) or WhatsApp.
 * Served at /masters/customers/statement?id= because the static export can't pre-render ids (ADR-0003). Sending needs
 * party.statement.send and a channel the business has set up; WhatsApp also needs the party's opt-in. Every send is listed
 * below, including failed ones. Esc goes back to the party.
 */
export function StatementScreen({ kind }: { kind: "customers" | "suppliers" }) {
  const copy = COPY[kind];
  const id = useSearchParams().get("id") ?? "";
  const router = useRouter();
  const permissions = usePermissions();
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const check = customerLedgerFilter.safeParse({ from, to, branchId: "" });
  const rangeError = check.success ? undefined : check.error.issues[0]?.message;
  const range = rangeError ? {} : { from: from || undefined, to: to || undefined };

  const customerPreview = useCustomerLedger(kind === "customers" ? id : "", range, 0);
  const supplierPreview = useSupplierLedger(kind === "suppliers" ? id : "", range, 0);
  const preview = kind === "customers" ? customerPreview : supplierPreview;
  const channels = useStatementChannels(kind, id);
  const download = useDownloadStatement(kind, id);
  const send = useSendStatement(kind, id);
  const canSend = permissions.has("party.statement.send");
  const denied = (!permissions.isPending && !permissions.isError && !permissions.has("party.ledger.view")) || (preview.isError && isApiError(preview.error) && preview.error.status === 403);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape" && !e.defaultPrevented) router.push(id ? copy.details(id) : copy.list);
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [router, id, copy]);

  const name = kind === "customers" ? customerPreview.data?.customer?.name : supplierPreview.data?.supplier?.name;
  const eyebrow = (
    <>
      {copy.eyebrow}
      {id && (
        <>
          {" / "}
          <Link href={copy.details(id)} className="hover:text-ink" data-testid="statement-back">
            {name ?? "Details"}
          </Link>
        </>
      )}
    </>
  );
  const title = name ? `Statement for ${name}` : copy.title;

  if (denied) {
    return (
      <ReportPage eyebrow={eyebrow} title={title}>
        <Callout tone="warning">You don&rsquo;t have permission to see account statements. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }
  if (!id) {
    return (
      <ReportPage eyebrow={eyebrow} title={title}>
        <Callout tone="warning">
          Pick a {copy.noun} from the <Link href={copy.list} className="underline">list</Link> to make a statement.
        </Callout>
      </ReportPage>
    );
  }
  if (preview.isError && isApiError(preview.error) && preview.error.status === 404) {
    return (
      <div data-testid="statement-not-found">
        <ReportPage eyebrow={eyebrow} title={title}>
          <Callout tone="critical">This {copy.noun} doesn&rsquo;t exist. It may have been removed, or the link is wrong.</Callout>
        </ReportPage>
      </div>
    );
  }

  const ch = channels.data;
  const totals = preview.data?.totals;
  const opening = preview.data?.openingBalance;
  const empty = !preview.isPending && (preview.data?.totalItems ?? 0) === 0;

  const doSend = (channel: "EMAIL" | "WHATSAPP") =>
    send.mutate({ channel, ...range }, { onSuccess: (r) => toast.success(`Statement sent by ${CHANNEL[channel]} to ${r.recipient}.`), onError: (e) => toast.error(problemMessage(e, "Couldn’t send the statement.")) });
  const why = (channel: "EMAIL" | "WHATSAPP"): string | undefined => {
    if (!canSend) return "You can't send statements.";
    if (channel === "EMAIL") return !ch?.email ? "Email isn't set up for this business yet." : !ch.hasEmail ? "This party has no email address on record." : undefined;
    return !ch?.whatsapp ? "WhatsApp isn't set up for this business yet." : !ch.hasPhone ? "This party has no mobile number on record." : !ch.whatsappOptIn ? "This party hasn't agreed to WhatsApp messages." : undefined;
  };

  const filters = (
    <FilterBar onClear={() => { setFrom(""); setTo(""); }} canClear={Boolean(from || to)} data-testid="statement-filters">
      <Field label="From" error={rangeError}>
        <DatePicker value={from} onChange={setFrom} placeholder="Start" />
      </Field>
      <Field label="To">
        <DatePicker value={to} onChange={setTo} placeholder="Today" />
      </Field>
    </FilterBar>
  );

  return (
    <ReportPage
      eyebrow={eyebrow}
      title={title}
      description="The ledger of a period as a statement you can download or send."
      filters={filters}
      actions={
        <Link href={copy.ledger(id)} className="inline-flex h-8 items-center rounded-ctl border border-line px-3 text-[13px] font-medium text-ink hover:bg-hover pointer-coarse:h-10" data-testid="statement-ledger-link">
          Ledger
        </Link>
      }
    >
      {preview.isError && !rangeError && <Callout tone="critical">{problemMessage(preview.error, "Couldn’t load the statement.")}</Callout>}
      <Card className="flex flex-col gap-4 p-4" data-testid="statement-summary">
        {preview.isPending && !rangeError ? (
          <Skeleton className="h-20" />
        ) : (
          <dl className="grid grid-cols-2 gap-3 md:grid-cols-4">
            <div className="flex flex-col gap-1">
              <dt className="text-[12px] text-ink-3">Opening balance</dt>
              <dd className="font-display text-[18px] font-semibold tabular-nums text-ink">{opening ? balanceText(opening.amount, opening.side) : "–"}</dd>
            </div>
            <div className="flex flex-col gap-1">
              <dt className="text-[12px] text-ink-3">Entries</dt>
              <dd className="font-display text-[18px] font-semibold tabular-nums text-ink" data-testid="statement-entries">{preview.data?.totalItems ?? 0}</dd>
            </div>
            <div className="flex flex-col gap-1">
              <dt className="text-[12px] text-ink-3">Closing balance</dt>
              <dd className="font-display text-[18px] font-semibold tabular-nums text-ink" data-testid="statement-closing">{totals ? balanceText(totals.outstanding, totals.outstandingSide) : "–"}</dd>
            </div>
            <div className="flex flex-col gap-1">
              <dt className="text-[12px] text-ink-3">Period</dt>
              <dd className="text-[14px] text-ink">{from || to ? `${from ? formatDate(from) : "Start"} to ${to ? formatDate(to) : "today"}` : "All dates"}</dd>
            </div>
          </dl>
        )}
        {empty && <p className="text-[13px] text-ink-3">Nothing was posted in this period. The statement will show the opening balance only.</p>}
        <div className="flex flex-wrap items-center gap-2">
          <Button onClick={() => download.mutate(range, { onError: (e) => toast.error(problemMessage(e, "Couldn’t make the statement.")) })} disabled={Boolean(rangeError) || download.isPending} data-testid="statement-download" data-nav="export">
            Download PDF
          </Button>
          {(["EMAIL", "WHATSAPP"] as const).map((channel) => {
            const blocked = why(channel);
            return (
              <span key={channel} className="inline-flex flex-col">
                <Button variant="outline" onClick={() => doSend(channel)} disabled={Boolean(blocked) || Boolean(rangeError) || send.isPending} title={blocked} data-testid={`statement-send-${channel.toLowerCase()}`}>
                  {`Send by ${CHANNEL[channel]}`}
                </Button>
              </span>
            );
          })}
        </div>
        {canSend && !channels.isPending && (
          <ul className="list-disc pl-5 text-[12px] text-ink-3" data-testid="statement-blocked">
            {(["EMAIL", "WHATSAPP"] as const).map((c) => why(c) && <li key={c}>{`${CHANNEL[c]}: ${why(c)}`}</li>)}
          </ul>
        )}
        <p className="text-[12px] text-ink-3">WhatsApp sends your approved template with the period and closing balance; the PDF itself goes by email or download.</p>
      </Card>
      {canSend && (
        <Card className="flex flex-col gap-3 p-4" data-testid="statement-history">
          <h2 className="text-[14px] font-semibold text-ink">Sent so far</h2>
          {channels.isError ? (
            <Callout tone="critical">{problemMessage(channels.error, "Couldn’t load what was sent.")}</Callout>
          ) : channels.isPending ? (
            <Skeleton className="h-10" />
          ) : (ch?.history ?? []).length === 0 ? (
            <p className="text-[13px] text-ink-3">Nothing has been sent yet.</p>
          ) : (
            <ul className="flex flex-col divide-y divide-line">
              {(ch?.history ?? []).map((h) => (
                <li key={h.id} className="flex flex-wrap items-center gap-x-3 gap-y-1 py-2 text-[13px]" data-testid="statement-sent-row">
                  <Badge tint={h.status === "SENT" ? "green" : "red"}>{h.status === "SENT" ? "Sent" : "Failed"}</Badge>
                  <span className="text-ink">{CHANNEL[(h.channel ?? "EMAIL") as keyof typeof CHANNEL]}</span>
                  <span className="font-mono text-[12px] text-ink-3">{h.recipient}</span>
                  <span className="text-ink-3">{h.from || h.to ? `${h.from ? formatDate(h.from) : "Start"} to ${h.to ? formatDate(h.to) : "today"}` : "All dates"}</span>
                  <span className="tabular-nums text-ink-3">{`Closing ${balanceText(h.closingAmount, h.closingSide)}`}</span>
                  <span className="ml-auto text-ink-3">{formatInstantInZone(h.sentAt, ZONE)}</span>
                </li>
              ))}
            </ul>
          )}
        </Card>
      )}
    </ReportPage>
  );
}
