"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { CentralControl, OutletOverride } from "@marunthagam/api-client";
import { Button, Callout, ConfirmDialog, DataList, Field, Input, Select, formatDate, type DataColumn } from "@marunthagam/ui";
import { outletOverrideForm } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useCentralRecords, useClearOutletOverride, useOutletOverrides, useSetOutletOverride } from "../queries";

/** What outlets have changed for themselves, with a way for an outlet manager to set one (only for fields head office allowed) and for head office to clear one. */
export function OverridesPanel({ status }: { status: CentralControl }) {
  const permissions = usePermissions();
  const canSet = (status.canOverride ?? false) || permissions.has("central.override.set");
  const canManage = status.canManage ?? false;
  const [branchFilter, setBranchFilter] = useState("");
  const list = useOutletOverrides(branchFilter || undefined, undefined);
  const set = useSetOutletOverride();
  const clear = useClearOutletOverride();
  const [form, setForm] = useState({ branchId: "", entity: "", entityId: "", field: "", value: "" });
  const [search, setSearch] = useState("");
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const [clearing, setClearing] = useState<OutletOverride | null>(null);
  const records = useCentralRecords(form.entity, search);
  const allowedFields = (status.policy ?? []).filter((e) => e.entity === form.entity).flatMap((e) => (e.fields ?? []).filter((f) => f.allowed));
  const entityOptions = (status.policy ?? []).filter((e) => (e.fields ?? []).some((f) => f.allowed)).map((e) => ({ value: e.entity ?? "", label: e.label ?? "" }));
  const outletOptions = (status.outlets ?? []).filter((o) => !o.headOffice).map((o) => ({ value: o.id ?? "", label: o.name ?? "" }));

  const submit = () => {
    const check = outletOverrideForm.safeParse(form);
    const found: Record<string, string> = {};
    if (!check.success) check.error.issues.forEach((i) => { found[String(i.path[0])] = found[String(i.path[0])] ?? i.message; });
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    setError(null);
    set.mutate({ id: crypto.randomUUID(), ...form, value: form.value.trim() }, {
      onSuccess: () => { toast.success("Saved for the outlet."); setForm((f) => ({ ...f, value: "" })); },
      onError: (e) => setError(problemMessage(e, "Couldn’t save. Try again.")),
    });
  };
  const clearButton = (o: OutletOverride) => (canManage ? <Button size="sm" variant="ghost" onClick={() => setClearing(o)} data-testid="cc-clear">Clear</Button> : null);
  const setText = (o: OutletOverride) => `${formatDate((o.at ?? "").slice(0, 10))}${o.by ? ` · ${o.by}` : ""}`;
  const columns: DataColumn<OutletOverride>[] = [
    { id: "outlet", header: "Outlet", track: "minmax(0,1fr)", cell: (o) => o.branchName },
    { id: "what", header: "Record", track: "minmax(0,1.4fr)", cell: (o) => <><span className="block">{o.entityLabel}</span><span className="block text-[12.5px] text-ink-3">{o.fieldLabel}</span></> },
    { id: "value", header: "Outlet's value", track: "minmax(0,1fr)", cell: (o) => o.value },
    { id: "by", header: "Set", track: "minmax(0,1fr)", cell: setText },
    { id: "act", header: "", track: "80px", cell: clearButton },
  ];
  return (
    <div className="flex flex-col gap-4" data-testid="cc-overrides">
      {error && <Callout tone="critical" data-testid="cc-error">{error}</Callout>}
      <Select aria-label="Filter by outlet" value={branchFilter} onValueChange={(v) => setBranchFilter(v === "all" ? "" : v)} options={[{ value: "all", label: "Every outlet" }, ...outletOptions]} placeholder="Every outlet" className="w-56" />
      <DataList items={list.data ?? []} getKey={(o) => o.id ?? ""} columns={columns} stacked={(o) => (<><span className="font-medium">{o.branchName} · {o.entityLabel}</span><span className="text-[12.5px] text-ink-3">{o.fieldLabel}: {o.value} · {setText(o)}</span><span>{clearButton(o)}</span></>)} loading={list.isPending} emptyTitle="No outlet has changed anything for itself." data-testid="cc-override-list" />
      {canSet && (
        <div className="flex max-w-xl flex-col gap-3" data-testid="cc-override-form">
          <h2 className="text-[13px] font-medium text-ink">Change a field for an outlet</h2>
          {entityOptions.length === 0 ? <Callout tone="info">No field is open to outlets yet. Choose some under Override rules.</Callout> : (
            <>
              <Field label="Outlet" error={errors.branchId}><Select value={form.branchId} onValueChange={(v) => setForm({ ...form, branchId: v })} options={outletOptions} placeholder="Choose an outlet" /></Field>
              <Field label="What" error={errors.entity}><Select value={form.entity} onValueChange={(v) => { setForm({ ...form, entity: v, entityId: "", field: "" }); setSearch(""); }} options={entityOptions} placeholder="Choose what to change" /></Field>
              {form.entity && (
                <>
                  <Field label="Find the record"><Input value={search} onChange={(e) => setSearch(e.target.value)} placeholder="Type to search" data-testid="cc-search" /></Field>
                  <Field label="Record" error={errors.entityId}><Select value={form.entityId} onValueChange={(v) => setForm({ ...form, entityId: v })} options={(records.data ?? []).map((r) => ({ value: r.id ?? "", label: r.label ?? "" }))} placeholder="Choose the record" /></Field>
                  <Field label="Field" error={errors.field}><Select value={form.field} onValueChange={(v) => setForm({ ...form, field: v })} options={allowedFields.map((f) => ({ value: f.field ?? "", label: f.label ?? "" }))} placeholder="Choose the field" /></Field>
                  <Field label="Value for this outlet" error={errors.value}><Input value={form.value} onChange={(e) => setForm({ ...form, value: e.target.value })} data-testid="cc-value" /></Field>
                </>
              )}
              <div><Button onClick={submit} loading={set.isPending} data-testid="cc-override-save">Save for the outlet</Button></div>
            </>
          )}
        </div>
      )}
      <ConfirmDialog open={clearing !== null} onOpenChange={(o) => !o && setClearing(null)} title="Clear this override?" description="The outlet goes back to the central value." confirmLabel="Clear it" pending={clear.isPending}
        onConfirm={() => clearing && clear.mutate(clearing.id ?? "", { onSuccess: () => setClearing(null), onError: (e) => { setError(problemMessage(e, "Couldn’t clear it.")); setClearing(null); } })} />
    </div>
  );
}
