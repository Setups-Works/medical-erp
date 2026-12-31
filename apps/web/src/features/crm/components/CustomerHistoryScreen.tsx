"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect } from "react";
import { isApiError } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, PageHeader, Skeleton, Tabs, TabsContent, TabsList, TabsTrigger, formatDate, formatMoney } from "@marunthagam/ui";
import { PartyMergedNotice } from "@/features/party/components/PartyMergedNotice";
import { creditDaysText, customerHref, customerLedgerHref } from "@/features/party/utils";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useCustomerHistorySummary } from "../queries";
import { customerHistoryHref } from "../utils";
import { CustomerHistoryBills } from "./CustomerHistoryBills";
import { CustomerHistoryOutstandingCard } from "./CustomerHistoryOutstandingCard";
import { CustomerHistoryPrescriptions } from "./CustomerHistoryPrescriptions";
import { CustomerHistoryRefill } from "./CustomerHistoryRefill";
import { CustomerHistoryReturns } from "./CustomerHistoryReturns";

const LINK_CLASS = "inline-flex h-8 items-center rounded-ctl border border-line px-3 text-[13px] font-medium text-ink hover:bg-hover pointer-coarse:h-10";

/** What this page does not do (said on the page, never silently missing). */

/**
 * Customer purchase history, "customer 360" (/crm/customers/[id], CRM-01), served at /crm/customers/detail?id= because the static
 * export can't pre-render ids (ADR-0003). One retail customer: header figures, the outstanding card, then Bills, Returns,
 * Prescriptions and doctors, and the refill pattern. Needs party.customer.view; the API checks every call and decides what each
 * section may show: the prescription section is only there for people who may view prescriptions (and asks for a purpose, every read is
 * recorded), the outstanding card only for people who may see outstanding amounts. Read only. Esc goes back to the customer.
 */
export function CustomerHistoryScreen() {
  const id = useSearchParams().get("id") ?? "";
  const router = useRouter();
  const permissions = usePermissions();
  const summary = useCustomerHistorySummary(id);
  const status = summary.isError && isApiError(summary.error) ? summary.error.status : undefined;
  const denied = (!permissions.isPending && !permissions.isError && !permissions.has("party.customer.view")) || status === 403;

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape" && !e.defaultPrevented) router.push(id ? customerHref(id) : "/crm/customers/");
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [router, id]);

  const data = summary.data;
  const customer = data?.customer;
  const header = (
    <PageHeader
      eyebrow={
        <>
          CRM /{" "}
          {id ? (
            <Link href={customerHref(id)} className="hover:text-ink" data-testid="history-back">
              {customer?.name ?? "Customer"}
            </Link>
          ) : (
            "Customer history"
          )}
        </>
      }
      title={
        <span className="inline-flex flex-wrap items-center gap-2">
          {customer?.name ? `Purchase history of ${customer.name}` : "Customer purchase history"}
          {customer && customer.active === false && <Badge tint="slate">Inactive</Badge>}
        </span>
      }
      description="Bills, returns, prescriptions, what is owed and what they buy again, on one page."
      actions={
        id ? (
          <div className="flex flex-wrap items-center gap-2">
            <Link href={customerHref(id)} className={LINK_CLASS} data-testid="history-details-link">
              Customer details
            </Link>
            {permissions.has("party.ledger.view") && (
              <Link href={customerLedgerHref(id)} className={LINK_CLASS} data-testid="history-ledger-link">
                Ledger
              </Link>
            )}
          </div>
        ) : undefined
      }
      className="mb-0"
    />
  );

  if (denied) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to see customer history. Ask the business owner if you need it.</Callout>
      </div>
    );
  }
  if (!id) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">
          <Link href="/crm/customers/" className="underline">Find a customer</Link> to see their purchase history.
        </Callout>
      </div>
    );
  }
  if (summary.isError) {
    const notFound = status === 404 || status === 400;
    return (
      <div className="flex flex-col gap-4" data-testid={notFound ? "customer-not-found" : undefined}>
        {header}
        <Callout
          tone="critical"
          action={
            notFound ? (
              <Link href="/masters/customers/" className={LINK_CLASS}>
                Back to customers
              </Link>
            ) : (
              <Button variant="outline" size="sm" onClick={() => void summary.refetch()} data-testid="history-retry">
                Try again
              </Button>
            )
          }
        >
          {notFound ? "This customer doesn’t exist, or has no purchase history (only retail customers do). The link may be wrong." : problemMessage(summary.error, "Couldn't load this customer's history.")}
        </Callout>
      </div>
    );
  }
  if (summary.isPending || !data || !customer) {
    return (
      <div className="flex flex-col gap-4" aria-busy="true">
        {header}
        <Skeleton className="h-24 w-full" />
        <Skeleton className="h-64 w-full" />
      </div>
    );
  }

  const access = data.access;
  const merged = Boolean(customer.mergedIntoId);
  const figures = data.figures;
  const cards = [
    { label: "Bills", value: String(figures?.billCount ?? 0), hint: figures?.firstPurchaseDate ? `First ${formatDate(figures.firstPurchaseDate)}, last ${formatDate(figures.lastPurchaseDate)}` : "No bills yet" },
    { label: "Total billed", value: formatMoney(figures?.totalBilled), hint: "Bills less credit notes" },
    { label: "Average bill", value: formatMoney(figures?.averageBill), hint: "Bills only, before credit notes" },
    { label: "Returns", value: String(figures?.returnCount ?? 0), hint: `${formatMoney(figures?.creditNotesTotal)} in credit notes` },
  ];
  const tabs = [
    { value: "bills", label: "Bills", show: true },
    { value: "returns", label: "Returns", show: access?.returnsVisible !== false },
    { value: "prescriptions", label: "Prescriptions and doctors", show: access?.prescriptionsVisible === true },
    { value: "refill", label: "Refill pattern", show: true },
  ].filter((t) => t.show);

  return (
    <div className="flex flex-col gap-4">
      {header}
      <PartyMergedNotice intoId={customer.mergedIntoId} intoName={customer.mergedIntoName} href={customerHistoryHref} noun="customer" />
      <Card className="flex flex-col gap-2 p-4" data-testid="history-customer">
        <dl className="grid grid-cols-2 gap-3 md:grid-cols-4">
          <Item label="Code" value={customer.code} />
          <Item label="Phone" value={customer.phone} />
          <Item label="Group" value={customer.groupName} />
          <Item label="Credit" value={customer.creditDays == null && customer.creditLimit == null ? "Not set" : [customer.creditDays == null ? "" : creditDaysText({ creditDays: customer.creditDays }), customer.creditLimit == null ? "" : `limit ${formatMoney(customer.creditLimit)}`].filter(Boolean).join(", ")} />
        </dl>
      </Card>
      {!merged && (
        <div className="grid grid-cols-1 gap-3 xl:grid-cols-[1fr_320px]">
          <dl className="grid grid-cols-2 gap-3 md:grid-cols-4 xl:grid-cols-2 2xl:grid-cols-4" data-testid="history-figures">
            {cards.map((c) => (
              <Card key={c.label} className="flex flex-col gap-1 p-4">
                <dt className="text-[12px] text-ink-3">{c.label}</dt>
                <dd className="font-display text-[20px] leading-none font-semibold tabular-nums text-ink">{c.value}</dd>
                <dd className="text-[12px] text-ink-3">{c.hint}</dd>
              </Card>
            ))}
          </dl>
          {data.outstanding && <CustomerHistoryOutstandingCard outstanding={data.outstanding} customerId={id} />}
        </div>
      )}
      {!merged && (
        <Tabs defaultValue="bills" data-testid="history-tabs">
          <TabsList aria-label="Customer history">
            {tabs.map((t) => (
              <TabsTrigger key={t.value} value={t.value} data-testid={`history-tab-${t.value}`}>
                {t.label}
              </TabsTrigger>
            ))}
          </TabsList>
          <TabsContent value="bills">
            <CustomerHistoryBills customerId={id} />
          </TabsContent>
          {access?.returnsVisible !== false && (
            <TabsContent value="returns">
              <CustomerHistoryReturns customerId={id} />
            </TabsContent>
          )}
          {access?.prescriptionsVisible === true && (
            <TabsContent value="prescriptions">
              <CustomerHistoryPrescriptions customerId={id} />
            </TabsContent>
          )}
          <TabsContent value="refill">
            <CustomerHistoryRefill refill={data.refill} />
          </TabsContent>
        </Tabs>
      )}
      <ul className="list-disc pl-5 text-[12px] text-ink-3" data-testid="history-notes">
        {(data.notes ?? []).map((n) => (
          <li key={n}>{n}</li>
        ))}
      </ul>
      <p className="text-[12px] text-ink-3" data-testid="history-more">
        This page only reads. Send refill reminders from <Link href="/crm/reminders/?type=refill" className="underline underline-offset-2 hover:text-ink">Reminders</Link>, see points in <Link href="/crm/loyalty/transactions/" className="underline underline-offset-2 hover:text-ink">Loyalty</Link> and problems in <Link href="/crm/complaints/" className="underline underline-offset-2 hover:text-ink">Complaints</Link>.
      </p>
    </div>
  );
}

function Item({ label, value }: { label: string; value?: string | null }) {
  return (
    <div className="flex flex-col gap-1">
      <dt className="text-[12px] text-ink-3">{label}</dt>
      <dd className="text-[13.5px] text-ink">{value || "Not set"}</dd>
    </div>
  );
}
