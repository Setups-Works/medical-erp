"use client";

import Link from "next/link";
import { useState } from "react";
import { toast } from "sonner";
import type { CompanyDiscount, PriceRule } from "@marunthagam/api-client";
import { Badge, Button, Callout, Checkbox, DataList, DatePicker, Field, Input, Pagination, ReportPage, Segmented, Select, Skeleton, Tabs, TabsContent, TabsList, TabsTrigger, formatDate, formatMoney, type DataColumn } from "@marunthagam/ui";
import { companyDiscountForm, priceRuleForm } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { ItemPicker, type Picked } from "@/features/pricing/components/ItemPicker";
import { RetailerPicker } from "@/features/pricing/components/RetailerPicker";
import { usePriceLists } from "@/features/pricing/priceListQueries";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { PRICING_PAGE_SIZE, useCompanyDiscounts, usePriceRules, useRateCheck, useSavePriceRule, useSaveCompanyDiscount } from "../queries";
import { ManufacturerPicker, type PickedManufacturer } from "./ManufacturerPicker";

const ALL = "ALL";
const KIND_LABEL: Record<string, string> = { MRP_LESS_PCT: "MRP less a percent", COST_PLUS_PCT: "Cost plus a percent" };
const SCOPE_LABEL: Record<string, string> = { ALL: "All medicines", MANUFACTURER: "One manufacturer", ITEM: "One medicine" };
const STATUS_OPTIONS = [{ value: ALL, label: "All" }, { value: "ACTIVE", label: "Active" }, { value: "INACTIVE", label: "Switched off" }];

/**
 * Distributor pricing (/wholesale/pricing, PRC-02 / PRC-03 / PRC-11): how a customer's rate is worked out. Rate levels are the price lists (their own page).
 * Margin rules give a price list a rate for medicines it has no explicit rate for (MRP less 20% = PTR, or cost plus a percent, never above the MRP); company
 * discounts give a manufacturer's medicines a default discount for everyone or for one rate level; the rate check shows what one customer pays for one
 * medicine and why. They fill a new sales order line; nothing posted changes. Needs pricing.rule.view; changes need pricing.rule.manage. The API checks every call.
 */
export function DistributorPricingScreen() {
  const permissions = usePermissions();
  const denied = !permissions.isPending && !permissions.isError && !permissions.has("pricing.rule.view");
  const canManage = permissions.has("pricing.rule.manage");
  const [tab, setTab] = useState("rules");
  const header = { eyebrow: "Wholesale", title: "Distributor pricing", description: "Rate levels, margin rules and company-wise discounts: how each customer's rate is worked out." };
  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see distributor pricing. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }
  return (
    <ReportPage {...header} actions={<Link href="/wholesale/price-lists/" className="text-[13px] font-medium text-ink underline underline-offset-4" data-testid="dp-lists-link">Rate levels (price lists)</Link>}>
      <Tabs value={tab} onValueChange={setTab}>
        <TabsList aria-label="Distributor pricing sections">
          <TabsTrigger value="rules" data-testid="dp-tab-rules">Margin rules</TabsTrigger>
          <TabsTrigger value="discounts" data-testid="dp-tab-discounts">Company discounts</TabsTrigger>
          <TabsTrigger value="check" data-testid="dp-tab-check">Rate check</TabsTrigger>
        </TabsList>
        <TabsContent value="rules"><RulesTab canManage={canManage} /></TabsContent>
        <TabsContent value="discounts"><DiscountsTab canManage={canManage} /></TabsContent>
        <TabsContent value="check"><RateCheckTab /></TabsContent>
      </Tabs>
    </ReportPage>
  );
}

// ---------------------------------------------------------------- margin rules (PRC-03)

function RulesTab({ canManage }: { canManage: boolean }) {
  const lists = usePriceLists(true);
  const [list, setList] = useState(ALL);
  const [status, setStatus] = useState(ALL);
  const [page, setPage] = useState(0);
  const [editing, setEditing] = useState<PriceRule | "new" | null>(null);
  const q = usePriceRules({ priceListId: list === ALL ? undefined : list, status: status === ALL ? undefined : status }, page);
  const columns: DataColumn<PriceRule>[] = [
    { id: "list", header: "Price list", track: "minmax(0,1fr)", className: "truncate", cell: (r) => r.priceListName },
    { id: "scope", header: "Applies to", track: "minmax(0,1.3fr)", className: "truncate text-ink-2", cell: (r) => (r.scopeName ? `${SCOPE_LABEL[r.scopeType ?? ""]}: ${r.scopeName}` : SCOPE_LABEL[r.scopeType ?? ""]) },
    { id: "rule", header: "Rate", track: "minmax(0,1fr)", cell: (r) => r.description?.split(" for ")[0] },
    { id: "status", header: "", track: "110px", cell: (r) => <Badge tint={r.active ? "green" : "slate"}>{r.active ? "Active" : "Switched off"}</Badge> },
    { id: "act", header: "", track: "80px", className: "text-right", cell: (r) => (canManage ? <Button variant="link" size="sm" className="h-auto p-0" onClick={() => setEditing(r)} data-testid="rule-edit">Change</Button> : null) },
  ];
  const stacked = (r: PriceRule) => (
    <>
      <span className="flex items-center gap-2"><span className="min-w-0 flex-1 truncate text-[13.5px] font-medium text-ink">{r.priceListName}</span><Badge tint={r.active ? "green" : "slate"}>{r.active ? "Active" : "Off"}</Badge></span>
      <span className="text-[12.5px] text-ink-2">{r.description}</span>
      {canManage && <Button variant="link" size="sm" className="h-auto self-start p-0" onClick={() => setEditing(r)}>Change</Button>}
    </>
  );
  return (
    <div className="flex flex-col gap-3">
      <div className="flex flex-col gap-2 sm:flex-row sm:flex-wrap sm:items-center">
        <Select value={list} onValueChange={(v) => { setList(v); setPage(0); }} options={[{ value: ALL, label: "All price lists" }, ...(lists.data?.priceLists ?? []).map((l) => ({ value: l.id ?? "", label: l.name ?? "" }))]} className="sm:w-56" aria-label="Price list" />
        <Segmented aria-label="Status" value={status} onValueChange={(v) => { setStatus(v); setPage(0); }} options={STATUS_OPTIONS} />
        {canManage && <Button onClick={() => setEditing("new")} data-testid="rule-new">Add a rule</Button>}
      </div>
      <p className="text-[12.5px] text-ink-3">An explicit rate on the price list always wins. Otherwise the most specific active rule works the rate out: one medicine, then one manufacturer, then all. A rate is never above the MRP.</p>
      {q.isError ? <Callout tone="critical">{problemMessage(q.error, "Couldn’t load the rules.")}</Callout> : <DataList items={q.data?.items ?? []} getKey={(r) => r.id ?? ""} columns={columns} stacked={stacked} loading={q.isPending} emptyTitle="No margin rules yet." data-testid="rule-list" />}
      <Pagination page={page} size={PRICING_PAGE_SIZE} totalItems={q.data?.totalItems ?? 0} totalPages={q.data?.totalPages ?? 0} onPageChange={setPage} busy={q.isFetching} noun="rules" />
      <FormSheet open={editing !== null} title={editing === "new" ? "Add a margin rule" : "Change the rule"} onClose={() => setEditing(null)}>
        {editing && <RuleForm rule={editing === "new" ? null : editing} onDone={() => setEditing(null)} />}
      </FormSheet>
    </div>
  );
}

function RuleForm({ rule, onDone }: { rule: PriceRule | null; onDone: () => void }) {
  const lists = usePriceLists(true);
  const save = useSavePriceRule();
  const [priceListId, setPriceListId] = useState(rule?.priceListId ?? "");
  const [scopeType, setScopeType] = useState<string>(rule?.scopeType ?? "ALL");
  const [item, setItem] = useState<Picked>(rule?.scopeType === "ITEM" ? { id: rule.scopeId ?? "", name: rule.scopeName ?? "" } : null);
  const [mfr, setMfr] = useState<PickedManufacturer>(rule?.scopeType === "MANUFACTURER" ? { id: rule.scopeId ?? "", name: rule.scopeName ?? "" } : null);
  const [kind, setKind] = useState<string>(rule?.kind ?? "MRP_LESS_PCT");
  const [pct, setPct] = useState(rule?.pct ?? "");
  const [active, setActive] = useState(rule?.active ?? true);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const scopeId = scopeType === "ITEM" ? (item?.id ?? "") : scopeType === "MANUFACTURER" ? (mfr?.id ?? "") : "";
  const submit = () => {
    const check = priceRuleForm.safeParse({ priceListId, scopeType, scopeId, kind, pct });
    if (!check.success) return setErrors(Object.fromEntries(check.error.issues.map((i) => [String(i.path[0]), i.message])));
    setErrors({});
    setError(null);
    save.mutate({ id: rule?.id, version: rule?.version, active, body: { priceListId, scopeType, scopeId: scopeId || undefined, kind, pct: pct.trim() } }, { onSuccess: () => { toast.success("Rule saved."); onDone(); }, onError: (e) => setError(problemMessage(e, "Couldn’t save the rule.")) });
  };
  return (
    <div className="flex flex-col gap-4" data-testid="rule-form">
      {error && <Callout tone="critical" data-testid="rule-error">{error}</Callout>}
      <Field label="Price list" error={errors.priceListId} required>
        <Select value={priceListId} onValueChange={setPriceListId} disabled={Boolean(rule)} options={(lists.data?.priceLists ?? []).map((l) => ({ value: l.id ?? "", label: l.name ?? "" }))} placeholder="Choose the price list" data-testid="rule-list-select" />
      </Field>
      <Field label="Applies to" error={errors.scopeType}>
        <Segmented aria-label="Applies to" value={scopeType} onValueChange={(v) => !rule && setScopeType(v)} options={Object.entries(SCOPE_LABEL).map(([value, label]) => ({ value, label }))} />
      </Field>
      {scopeType === "ITEM" && <ItemPicker label="Medicine" value={item} onChange={setItem} error={errors.scopeId} locked={Boolean(rule)} required testId="rule-item" />}
      {scopeType === "MANUFACTURER" && <ManufacturerPicker value={mfr} onChange={setMfr} error={errors.scopeId} locked={Boolean(rule)} />}
      <Field label="How the rate is worked out" error={errors.kind}>
        <Select value={kind} onValueChange={setKind} options={Object.entries(KIND_LABEL).map(([value, label]) => ({ value, label }))} />
      </Field>
      <Field label={kind === "MRP_LESS_PCT" ? "Percent below the MRP" : "Mark-up percent on cost"} hint={kind === "MRP_LESS_PCT" ? "20 means PTR = MRP less 20%." : "The rate is never above the MRP."} error={errors.pct} required>
        <Input inputMode="decimal" value={pct} onChange={(e) => setPct(e.target.value)} data-testid="rule-pct" />
      </Field>
      {rule && <label className="flex items-center gap-2 text-[13.5px] text-ink"><Checkbox checked={active} onChange={(e) => setActive(e.target.checked)} />Rule is active</label>}
      <div className="flex justify-end"><Button onClick={submit} loading={save.isPending} data-testid="rule-save">Save</Button></div>
    </div>
  );
}

// ---------------------------------------------------------------- company-wise discounts (PRC-11)

function DiscountsTab({ canManage }: { canManage: boolean }) {
  const [status, setStatus] = useState("ACTIVE");
  const [page, setPage] = useState(0);
  const [editing, setEditing] = useState<CompanyDiscount | "new" | null>(null);
  const q = useCompanyDiscounts(status === ALL ? "" : status, page);
  const columns: DataColumn<CompanyDiscount>[] = [
    { id: "mfr", header: "Manufacturer", track: "minmax(0,1.5fr)", className: "truncate font-medium", cell: (d) => d.manufacturerName },
    { id: "level", header: "Rate level", track: "minmax(0,1fr)", className: "truncate text-ink-2", cell: (d) => d.priceListName ?? "Every customer" },
    { id: "pct", header: "Discount", track: "90px", className: "text-right tabular-nums", cell: (d) => `${d.discountPct}%` },
    { id: "period", header: "Valid", track: "minmax(0,1.2fr)", className: "text-ink-2", cell: (d) => `${formatDate(d.validFrom ?? "")}${d.validTo ? ` to ${formatDate(d.validTo)}` : " onwards"}` },
    { id: "status", header: "", track: "110px", cell: (d) => <Badge tint={d.active ? "green" : "slate"}>{d.active ? "Active" : "Switched off"}</Badge> },
    { id: "act", header: "", track: "80px", className: "text-right", cell: (d) => (canManage ? <Button variant="link" size="sm" className="h-auto p-0" onClick={() => setEditing(d)} data-testid="disc-edit">Change</Button> : null) },
  ];
  const stacked = (d: CompanyDiscount) => (
    <>
      <span className="flex items-center gap-2"><span className="min-w-0 flex-1 truncate text-[13.5px] font-medium text-ink">{d.manufacturerName}</span><Badge tint={d.active ? "green" : "slate"}>{d.active ? "Active" : "Off"}</Badge></span>
      <span className="text-[12.5px] text-ink-2">{d.discountPct}% · {d.priceListName ?? "every customer"}</span>
      {canManage && <Button variant="link" size="sm" className="h-auto self-start p-0" onClick={() => setEditing(d)}>Change</Button>}
    </>
  );
  return (
    <div className="flex flex-col gap-3">
      <div className="flex flex-col gap-2 sm:flex-row sm:items-center">
        <Segmented aria-label="Status" value={status} onValueChange={(v) => { setStatus(v); setPage(0); }} options={STATUS_OPTIONS} />
        {canManage && <Button onClick={() => setEditing("new")} data-testid="disc-new">Add a discount</Button>}
      </div>
      <p className="text-[12.5px] text-ink-3">A manufacturer&rsquo;s discount fills the line discount of a sales order for its medicines. A discount for a rate level replaces the general one for those customers.</p>
      {q.isError ? <Callout tone="critical">{problemMessage(q.error, "Couldn’t load the discounts.")}</Callout> : <DataList items={q.data?.items ?? []} getKey={(d) => d.id ?? ""} columns={columns} stacked={stacked} loading={q.isPending} emptyTitle="No company discounts yet." data-testid="disc-list" />}
      <Pagination page={page} size={PRICING_PAGE_SIZE} totalItems={q.data?.totalItems ?? 0} totalPages={q.data?.totalPages ?? 0} onPageChange={setPage} busy={q.isFetching} noun="discounts" />
      <FormSheet open={editing !== null} title={editing === "new" ? "Add a company discount" : "Change the discount"} onClose={() => setEditing(null)}>
        {editing && <DiscountForm discount={editing === "new" ? null : editing} onDone={() => setEditing(null)} />}
      </FormSheet>
    </div>
  );
}

function DiscountForm({ discount, onDone }: { discount: CompanyDiscount | null; onDone: () => void }) {
  const lists = usePriceLists(true);
  const save = useSaveCompanyDiscount();
  const [mfr, setMfr] = useState<PickedManufacturer>(discount ? { id: discount.manufacturerId ?? "", name: discount.manufacturerName ?? "" } : null);
  const [priceListId, setPriceListId] = useState(discount?.priceListId ?? ALL);
  const [pct, setPct] = useState(discount?.discountPct ?? "");
  const [from, setFrom] = useState(discount?.validFrom ?? "");
  const [to, setTo] = useState(discount?.validTo ?? "");
  const [active, setActive] = useState(discount?.active ?? true);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const submit = () => {
    const check = companyDiscountForm.safeParse({ manufacturerId: mfr?.id ?? "", priceListId: priceListId === ALL ? "" : priceListId, discountPct: pct, validFrom: from, validTo: to });
    if (!check.success) return setErrors(Object.fromEntries(check.error.issues.map((i) => [String(i.path[0]), i.message])));
    setErrors({});
    setError(null);
    save.mutate({ id: discount?.id, version: discount?.version, active, body: { manufacturerId: mfr?.id ?? "", priceListId: priceListId === ALL ? undefined : priceListId, discountPct: pct.trim(), validFrom: from || undefined, validTo: to || undefined } },
      { onSuccess: () => { toast.success("Discount saved."); onDone(); }, onError: (e) => setError(problemMessage(e, "Couldn’t save the discount.")) });
  };
  return (
    <div className="flex flex-col gap-4" data-testid="disc-form">
      {error && <Callout tone="critical" data-testid="disc-error">{error}</Callout>}
      <ManufacturerPicker value={mfr} onChange={setMfr} error={errors.manufacturerId} locked={Boolean(discount)} />
      <Field label="For customers on" hint="Leave on every customer for a general discount.">
        <Select value={priceListId} onValueChange={setPriceListId} disabled={Boolean(discount)} options={[{ value: ALL, label: "Every customer" }, ...(lists.data?.priceLists ?? []).map((l) => ({ value: l.id ?? "", label: l.name ?? "" }))]} />
      </Field>
      <Field label="Discount %" error={errors.discountPct} required><Input inputMode="decimal" value={pct} onChange={(e) => setPct(e.target.value)} data-testid="disc-pct" /></Field>
      <Field label="Valid from" hint="Empty means today." error={errors.validFrom}><DatePicker value={from} onChange={setFrom} /></Field>
      <Field label="Valid to" hint="Empty means no end." error={errors.validTo}><DatePicker value={to} onChange={setTo} /></Field>
      {discount && <label className="flex items-center gap-2 text-[13.5px] text-ink"><Checkbox checked={active} onChange={(e) => setActive(e.target.checked)} />Discount is active</label>}
      <div className="flex justify-end"><Button onClick={submit} loading={save.isPending} data-testid="disc-save">Save</Button></div>
    </div>
  );
}

// ---------------------------------------------------------------- rate check (customer-specific rates)

function RateCheckTab() {
  const [customer, setCustomer] = useState<Picked>(null);
  const [item, setItem] = useState<Picked>(null);
  const q = useRateCheck(customer?.id ?? "", item?.id ?? "");
  const r = q.data;
  const source: Record<string, string> = { LIST: "An explicit rate on the customer's price list", MARGIN_RULE: "Worked out by a margin rule", NONE: "No rate: the price list has none and no rule applies" };
  return (
    <div className="flex flex-col gap-4" data-testid="check-tab">
      <div className="grid gap-4 sm:grid-cols-2">
        <RetailerPicker value={customer} onChange={setCustomer} />
        <ItemPicker label="Medicine" value={item} onChange={setItem} testId="check-item" />
      </div>
      {q.isError && <Callout tone="critical">{problemMessage(q.error, "Couldn’t check the rate.")}</Callout>}
      {customer && item && q.isPending && <Skeleton className="h-24" />}
      {r && (
        <dl className="grid grid-cols-[auto_1fr] gap-x-6 gap-y-1 text-[13.5px]" data-testid="check-result">
          <dt className="text-ink-3">Rate</dt><dd className="font-medium tabular-nums text-ink" data-testid="check-rate">{r.rate ? formatMoney(r.rate) : "None"}</dd>
          <dt className="text-ink-3">Why</dt><dd className="text-ink-2">{source[r.source ?? "NONE"]}{r.ruleDescription ? `: ${r.ruleDescription}` : ""}</dd>
          <dt className="text-ink-3">Rate level</dt><dd className="text-ink-2">{r.priceListName ?? "The customer has no price list"}</dd>
          <dt className="text-ink-3">MRP, cost</dt><dd className="tabular-nums text-ink-2">{r.mrp ? formatMoney(r.mrp) : "no stock"}{r.cost ? `, cost ${formatMoney(r.cost)}` : ""}</dd>
          <dt className="text-ink-3">Company discount</dt><dd className="text-ink-2" data-testid="check-discount">{r.companyDiscountPct ? `${r.companyDiscountPct}%${r.manufacturerName ? ` (${r.manufacturerName})` : ""}` : "None"}</dd>
        </dl>
      )}
    </div>
  );
}
