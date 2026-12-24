"use client";

import { useState } from "react";
import { Callout, Card, DataTable, DatePicker, Field, formatDate, formatMoney } from "@marunthagam/ui";
import { schemeClaimForm, schemeSettleForm } from "@marunthagam/validation";
import { RegisterForm } from "@/features/financeRegisters/RegisterForm";
import { indiaToday } from "@/features/platform/utils";
import { api } from "@/lib/api";
import { problemMessage } from "@/lib/problem";
import { PlanningPage } from "./PlanningPage";
import { useRefresh, useSchemeClaims } from "./queries";

/** /wholesale/scheme-claims (WHS-14). */
export function SchemeClaimsScreen() {
  return (
    <PlanningPage title="Scheme claims" description="Free goods given to retailers, against what you claim from manufacturers and receive." view="returns.claim.view" manage="returns.claim.manage">
      {(canManage) => <Body canManage={canManage} />}
    </PlanningPage>
  );
}

function Body({ canManage }: { canManage: boolean }) {
  const [to, setTo] = useState(() => String(indiaToday()));
  const [from, setFrom] = useState(() => `${String(indiaToday()).slice(0, 7)}-01`);
  const q = useSchemeClaims(from, to);
  const refresh = useRefresh();
  const open = (q.data?.claims ?? []).filter((c) => c.status === "SUBMITTED");
  return (
    <>
      <div className="flex flex-wrap gap-3">
        <Field label="From"><DatePicker value={from} onChange={setFrom} max={to} /></Field>
        <Field label="To"><DatePicker value={to} onChange={setTo} min={from} /></Field>
      </div>
      {q.isError && <Callout tone="critical">{problemMessage(q.error, "Couldn’t load the claims.")}</Callout>}
      <Card className="p-0">
        <DataTable label="Free goods given" rows={q.data?.given ?? []} loading={q.isPending} emptyTitle="No free goods in this period" getKey={(r) => r.manufacturerId ?? ""}
          columns={[
            { key: "maker", header: "Manufacturer", cell: (r) => r.manufacturerName },
            { key: "qty", header: "Free quantity", cell: (r) => r.freeQty, numeric: true },
            { key: "value", header: "Value at cost", cell: (r) => formatMoney(r.value), numeric: true },
          ]} />
      </Card>
      {canManage && (
        <RegisterForm title="Record a claim for this period" submit="Record claim" schema={schemeClaimForm}
          fields={[{ key: "manufacturerId", label: "Manufacturer", options: (q.data?.given ?? []).map((g) => ({ value: g.manufacturerId ?? "", label: g.manufacturerName ?? "" })) }, { key: "claimed", label: "Amount claimed", type: "decimal" }]}
          onSubmit={(v, id) => refresh(api.post("/api/v1/wholesale-planning/scheme-claims", { body: { id, manufacturerId: v.manufacturerId ?? "", from, to, claimed: v.claimed as never } }))} />
      )}
      <Card className="p-0">
        <DataTable label="Claims" rows={q.data?.claims ?? []} loading={q.isPending} emptyTitle="No claims yet" getKey={(r) => r.id ?? ""}
          columns={[
            { key: "maker", header: "Manufacturer", cell: (r) => r.manufacturerName },
            { key: "period", header: "Period", cell: (r) => `${formatDate(r.from ?? "")} to ${formatDate(r.to ?? "")}` },
            { key: "claimed", header: "Claimed", cell: (r) => formatMoney(r.claimed), numeric: true },
            { key: "received", header: "Received", cell: (r) => (r.received ? formatMoney(r.received) : "Waiting"), numeric: true },
            { key: "difference", header: "Difference", cell: (r) => formatMoney(r.difference), numeric: true },
            { key: "reference", header: "Reference", cell: (r) => r.reference ?? "" },
          ]} />
      </Card>
      {canManage && open.map((c) => (
        <RegisterForm key={c.id} title={`Settle ${c.manufacturerName}: ${formatDate(c.from ?? "")} to ${formatDate(c.to ?? "")}`} submit="Record receipt" schema={schemeSettleForm}
          fields={[{ key: "received", label: "Amount received", type: "decimal" }, { key: "reference", label: "Credit note or payment reference" }]}
          onSubmit={(v) => refresh(api.post("/api/v1/wholesale-planning/scheme-claims/{id}/settle", { params: { id: c.id ?? "" }, body: { received: v.received as never, reference: v.reference ?? "" } }))} />
      ))}
    </>
  );
}
