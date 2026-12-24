"use client";

import Link from "next/link";
import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Callout, Card, Field, PageHeader, Select, Skeleton } from "@marunthagam/ui";
import { api } from "@/lib/api";
import { problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";

/** /crm (CRM-03): customer engagement at a glance. */
export function CrmDashboardScreen() {
  const [days, setDays] = useState(90);
  const data = useQuery({ queryKey: keys.crmDashboard(days), queryFn: () => api.get("/api/v1/crm/dashboard", { query: { days } }) });
  const d = data.data;
  const tiles = [
    { label: "Open complaints", value: d?.openComplaints, note: "Not yet resolved", href: "/crm/complaints/" },
    { label: "Active customers", value: d?.activeCustomers, note: `Billed in the last ${days} days`, href: "/crm/customers/" },
    { label: "Refills due", value: d?.refillsDue, note: "Due in 7 days, or up to 30 days late", href: "/crm/customers/" },
    { label: "Points earned", value: d?.pointsEarned, note: `Last ${days} days`, href: "/crm/loyalty/transactions/" },
    { label: "Points redeemed", value: d?.pointsRedeemed, note: `Last ${days} days`, href: "/crm/loyalty/transactions/" },
    { label: "Members today", value: d?.members, note: "Running memberships", href: "/crm/memberships/" },
  ];
  return (
    <div className="flex flex-col gap-4">
      <PageHeader eyebrow="CRM" title="CRM dashboard" description="Customers, refills, complaints and loyalty." />
      <Field label="Period" className="max-w-48">
        <Select value={String(days)} onValueChange={(v) => setDays(Number(v))} options={[30, 90, 180, 365].map((n) => ({ value: String(n), label: `Last ${n} days` }))} />
      </Field>
      {data.isError && <Callout tone="critical">{problemMessage(data.error, "Couldn't load the dashboard.")}</Callout>}
      <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3" data-testid="crm-tiles">
        {tiles.map((t) => (
          <Link key={t.label} href={t.href}>
            <Card className="p-4 hover:bg-hover">
              <p className="text-[12.5px] text-ink-3">{t.label}</p>
              {data.isPending ? <Skeleton className="h-8 w-16" /> : <p className="font-mono text-[24px] text-ink">{t.value ?? "–"}</p>}
              <p className="text-[12.5px] text-ink-3">{t.note}</p>
            </Card>
          </Link>
        ))}
      </div>
    </div>
  );
}
