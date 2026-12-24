"use client";

import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { toast } from "sonner";
import type { StockAvailabilityRow, StockReservationRow } from "@marunthagam/api-client";
import { Badge, Button, Callout, ConfirmDialog, DataList, DatePicker, Field, Input, Pagination, ReportPage, SearchInput, Segmented, Select, Tabs, TabsContent, TabsList, TabsTrigger, type DataColumn, type Tint } from "@marunthagam/ui";
import { releaseReservationForm, reserveFormFor, type ReserveForm } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { ItemPicker } from "@/features/catalog/components/ItemPicker";
import { searchTerm } from "@/features/catalog/utils";
import { indiaToday } from "@/features/platform/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { usePermissions } from "@/hooks/usePermissions";
import { applyApiError, problemMessage } from "@/lib/problem";
import { RESERVATION_PAGE_SIZE, useAvailability, useAvailabilityOf, useReleaseReservation, useReservationOptions, useReservations, useReserve } from "../queries";

const ANY = "ALL";
const SOURCE_LABEL: Record<string, string> = { HELD_BILL: "Held bill", SALES_ORDER: "Sales order", MANUAL: "By hand" };
const STATUS_OPTIONS = [{ value: "ACTIVE", label: "Active" }, { value: "RELEASED", label: "Released" }, { value: ANY, label: "All" }];

/**
 * Stock reservation (/inventory/reservations, INV-17): what is claimed for confirmed sales orders, held bills and by hand, and what
 * is left available (on hand − reserved). Orders and held bills reserve on their own and release when cancelled or discarded; with
 * inventory.reservation.manage a person can reserve by hand (refused beyond what is available) and release a manual claim.
 * A claim moves no stock. The API limits rows to the branches the person works at and checks every call.
 */
export function ReservationsScreen() {
  const permissions = usePermissions();
  const options = useReservationOptions();
  const denied = !permissions.isPending && !permissions.isError && !permissions.has("inventory.reservation.view");
  const [tab, setTab] = useState("claims");
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [status, setStatus] = useState("ACTIVE");
  const [source, setSource] = useState(ANY);
  const [branch, setBranch] = useState(ANY);
  const [page, setPage] = useState(0);
  const [creating, setCreating] = useState(false);
  const [releasing, setReleasing] = useState<StockReservationRow | null>(null);
  const branchFilter = branch === ANY ? undefined : branch;
  const claims = useReservations({ status: status === ANY ? "ALL" : status, sourceType: source === ANY ? undefined : source, branchId: branchFilter, q }, page, !denied && tab === "claims");
  const avail = useAvailability({ branchId: branchFilter, q }, page, !denied && tab === "availability");
  const reset = <T,>(set: (v: T) => void) => (v: T) => {
    set(v);
    setPage(0);
  };
  const header = { eyebrow: "Inventory", title: "Stock reservation", description: "Stock claimed for orders and held bills, and what is left to sell." };
  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see reserved stock. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }
  const filters = (
    <div className="flex flex-col gap-2 sm:flex-row sm:flex-wrap sm:items-center" data-testid="resv-filters">
      <SearchInput value={search} onChange={reset(setSearch)} placeholder="Search medicine, code or reference" label="Search reservations" data-testid="resv-search" />
      {(options.data?.branches?.length ?? 0) > 1 && (
        <Select value={branch} onValueChange={reset(setBranch)} options={[{ value: ANY, label: "All branches" }, ...(options.data?.branches ?? []).map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))]} className="sm:w-52" aria-label="Branch" />
      )}
      {tab === "claims" && <Segmented aria-label="Status" value={status} onValueChange={reset(setStatus)} options={STATUS_OPTIONS} />}
      {tab === "claims" && <Select value={source} onValueChange={reset(setSource)} options={[{ value: ANY, label: "Any source" }, ...(options.data?.sourceTypes ?? []).map((s) => ({ value: s, label: SOURCE_LABEL[s] ?? s }))]} className="sm:w-44" aria-label="Source" />}
    </div>
  );
  const claimColumns: DataColumn<StockReservationRow>[] = [
    { id: "item", header: "Medicine", track: "minmax(0,2fr)", cell: (r) => (<><span className="block truncate text-[13.5px] font-medium text-ink">{r.itemName}</span><span className="block truncate text-[12px] text-ink-3">{r.reference ?? SOURCE_LABEL[r.sourceType ?? ""]}</span></>) },
    { id: "branch", header: "Branch", track: "minmax(0,1fr)", className: "truncate text-ink-2", cell: (r) => r.branchName },
    { id: "source", header: "Source", track: "110px", cell: (r) => SOURCE_LABEL[r.sourceType ?? ""] ?? r.sourceType },
    { id: "qty", header: "Reserved", track: "90px", className: "text-right tabular-nums font-medium", cell: (r) => r.qty },
    { id: "available", header: "Available", track: "100px", className: "text-right tabular-nums", cell: (r) => <span className={r.overReserved ? "text-critical" : "text-ink-2"}>{r.available}</span> },
    { id: "status", header: "Status", track: "130px", cell: (r) => <StatusBadge r={r} /> },
    { id: "act", header: "", track: "90px", className: "text-right", cell: (r) => (r.status === "ACTIVE" && r.sourceType === "MANUAL" && options.data?.canManage ? <Button variant="link" size="sm" className="h-auto p-0" onClick={() => setReleasing(r)} data-testid="resv-release">Release</Button> : null) },
  ];
  const claimStacked = (r: StockReservationRow) => (
    <>
      <span className="flex min-w-0 items-center gap-2"><span className="min-w-0 flex-1 truncate text-[13.5px] font-medium text-ink">{r.itemName}</span><StatusBadge r={r} /></span>
      <span className="text-[12px] text-ink-3">{r.qty} reserved · {SOURCE_LABEL[r.sourceType ?? ""]} · {r.branchName}{r.reference ? ` · ${r.reference}` : ""}</span>
      <span className="text-[12.5px] tabular-nums text-ink-2">{r.onHand} on hand, {r.available} available</span>
      {r.status === "ACTIVE" && r.sourceType === "MANUAL" && options.data?.canManage && <Button variant="link" size="sm" className="h-auto self-start p-0" onClick={() => setReleasing(r)}>Release</Button>}
    </>
  );
  const availColumns: DataColumn<StockAvailabilityRow>[] = [
    { id: "item", header: "Medicine", track: "minmax(0,2fr)", cell: (r) => <span className="block truncate text-[13.5px] font-medium text-ink">{r.itemName}</span> },
    { id: "branch", header: "Branch", track: "minmax(0,1fr)", className: "truncate text-ink-2", cell: (r) => r.branchName },
    { id: "onHand", header: "On hand", track: "90px", className: "text-right tabular-nums", cell: (r) => r.onHand },
    { id: "reserved", header: "Reserved", track: "90px", className: "text-right tabular-nums", cell: (r) => r.reserved },
    { id: "available", header: "Available", track: "100px", className: "text-right tabular-nums font-medium", cell: (r) => <span className={r.overReserved ? "text-critical" : undefined}>{r.available}</span> },
    { id: "state", header: "", track: "130px", cell: (r) => (r.overReserved ? <Badge tint="red">Over-reserved</Badge> : null) },
  ];
  const availStacked = (r: StockAvailabilityRow) => (
    <>
      <span className="flex min-w-0 items-center gap-2"><span className="min-w-0 flex-1 truncate text-[13.5px] font-medium text-ink">{r.itemName}</span>{r.overReserved && <Badge tint="red">Over-reserved</Badge>}</span>
      <span className="text-[12px] text-ink-3">{r.branchName}</span>
      <span className="text-[12.5px] tabular-nums text-ink-2">{r.onHand} on hand − {r.reserved} reserved = {r.available} available</span>
    </>
  );
  const list = tab === "claims" ? claims : avail;
  const body = (error: unknown, isError: boolean, node: React.ReactNode) => (isError ? <Callout tone="critical">{problemMessage(error, "Couldn’t load reservations.")}</Callout> : node);

  return (
    <>
      <ReportPage
        {...header}
        actions={options.data?.canManage ? <Button onClick={() => setCreating(true)} data-testid="resv-new">Reserve stock</Button> : undefined}
        filters={filters}
        figures={tab === "claims" && claims.data ? [{ label: "Active reservations", value: String(claims.data.activeCount ?? 0) }] : undefined}
        footer={<Pagination page={page} size={RESERVATION_PAGE_SIZE} totalItems={list.data?.totalItems ?? 0} totalPages={list.data?.totalPages ?? 0} onPageChange={setPage} busy={list.isFetching} noun={tab === "claims" ? "reservations" : "medicines"} />}
      >
        <Tabs value={tab} onValueChange={(t) => { setTab(t); setPage(0); }}>
          <TabsList aria-label="Reservation sections">
            <TabsTrigger value="claims" data-testid="tab-claims">Reservations</TabsTrigger>
            <TabsTrigger value="availability" data-testid="tab-availability">Availability</TabsTrigger>
          </TabsList>
          <TabsContent value="claims">
            {body(claims.error, claims.isError, <DataList items={claims.data?.items ?? []} getKey={(r) => r.id ?? ""} columns={claimColumns} stacked={claimStacked} loading={claims.isPending} emptyTitle={q || status !== "ACTIVE" || source !== ANY || branch !== ANY ? "No reservation matches." : "Nothing is reserved."} data-testid="resv-list" />)}
          </TabsContent>
          <TabsContent value="availability">
            {body(avail.error, avail.isError, <DataList items={avail.data?.items ?? []} getKey={(r) => `${r.branchId}-${r.itemId}`} columns={availColumns} stacked={availStacked} loading={avail.isPending} emptyTitle="No medicine has a reservation." data-testid="avail-list" />)}
          </TabsContent>
        </Tabs>
      </ReportPage>
      <FormSheet open={creating} title="Reserve stock" onClose={() => setCreating(false)}>
        <ReserveFormView onDone={() => setCreating(false)} />
      </FormSheet>
      <ReleaseDialog target={releasing} onClose={() => setReleasing(null)} />
    </>
  );
}

function StatusBadge({ r }: { r: StockReservationRow }) {
  const tint: Tint = r.status === "ACTIVE" ? (r.overReserved ? "red" : "green") : "slate";
  return <Badge tint={tint}>{r.status === "ACTIVE" ? (r.overReserved ? "Over-reserved" : "Active") : (r.releaseReason ?? "Released")}</Badge>;
}

/** Reserve by hand: branch, medicine, quantity, who it is for and an optional expiry. Shows what is available before asking. */
function ReserveFormView({ onDone }: { onDone: () => void }) {
  const options = useReservationOptions();
  const reserve = useReserve();
  const key = useIdempotencyKey();
  const today = indiaToday();
  const [formError, setFormError] = useState<string | null>(null);
  const [pickedName, setPickedName] = useState("");
  const only = options.data?.branches?.length === 1 ? options.data.branches[0]?.id : undefined;
  const form = useForm<ReserveForm>({ resolver: zodResolver(reserveFormFor(today, options.data?.manualMaxDays)), values: { branchId: only ?? "", itemId: "", qty: "", reference: "", expiresOn: "" } });
  const { errors, isSubmitting } = form.formState;
  const branchId = form.watch("branchId");
  const itemId = form.watch("itemId");
  const have = useAvailabilityOf(branchId, itemId);
  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await reserve.mutateAsync({ body: { branchId: v.branchId, itemId: v.itemId, qty: v.qty.trim(), reference: v.reference?.trim() || undefined, expiresOn: v.expiresOn || undefined }, key: key.get() });
      key.reset();
      toast.success("Stock reserved.");
      onDone();
    } catch (e) {
      setFormError(applyApiError(e, form.setError, { INVENTORY_RESERVATION_QTY_INVALID: "qty", INVENTORY_RESERVATION_EXCEEDS_AVAILABLE: "qty", INVENTORY_RESERVATION_EXPIRY_INVALID: "expiresOn", INVENTORY_RESERVATION_TEXT_INVALID: "reference", INVENTORY_RESERVATION_BRANCH_INVALID: "branchId", INVENTORY_RESERVATION_ITEM_NOT_FOUND: "itemId" }) ?? problemMessage(e, "Couldn’t reserve the stock."));
    }
  });
  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4" data-testid="resv-form">
      {formError && <Callout tone="critical" data-testid="resv-error">{formError}</Callout>}
      <Field label="Branch" error={errors.branchId?.message} required>
        <Controller control={form.control} name="branchId" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={(options.data?.branches ?? []).map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))} placeholder="Choose the branch" data-testid="resv-branch" />} />
      </Field>
      <Field label="Medicine" error={errors.itemId?.message} required hint={pickedName || undefined}>
        <ItemPicker value={null} onChange={(p) => { form.setValue("itemId", p?.id ?? "", { shouldValidate: true }); setPickedName(p?.name ?? ""); }} testId="resv-item" />
      </Field>
      {have.data && <p className="text-[13px] text-ink-2" data-testid="resv-available">{`${have.data.onHand} on hand, ${have.data.reserved} reserved, ${have.data.available} available.`}</p>}
      <Field label="Quantity" error={errors.qty?.message} required>
        <Input inputMode="decimal" {...form.register("qty")} data-testid="resv-qty" />
      </Field>
      <Field label="Reserved for" hint="Optional: the customer or order." error={errors.reference?.message}>
        <Input maxLength={200} {...form.register("reference")} data-testid="resv-reference" />
      </Field>
      <Field label="Hold until" hint="Optional. The reservation stops counting after this date." error={errors.expiresOn?.message}>
        <Controller control={form.control} name="expiresOn" render={({ field }) => <DatePicker value={field.value ?? ""} onChange={field.onChange} min={today} />} />
      </Field>
      <div className="flex justify-end">
        <Button type="submit" loading={isSubmitting} data-testid="resv-submit">Reserve</Button>
      </div>
    </form>
  );
}

function ReleaseDialog({ target, onClose }: { target: StockReservationRow | null; onClose: () => void }) {
  const release = useReleaseReservation();
  const [reason, setReason] = useState("");
  const [error, setError] = useState<string | undefined>();
  const submit = () => {
    if (!target) return;
    const check = releaseReservationForm.safeParse({ reason });
    if (!check.success) return setError(check.error.issues[0]?.message);
    release.mutate({ id: target.id ?? "", version: target.version ?? 0, reason: check.data.reason }, { onSuccess: () => { toast.success("Reservation released."); setReason(""); setError(undefined); onClose(); }, onError: (e) => setError(problemMessage(e, "Couldn’t release the reservation.")) });
  };
  return (
    <ConfirmDialog
      open={target !== null}
      onOpenChange={(o) => { if (!o) { setReason(""); setError(undefined); onClose(); } }}
      title={target ? `Release ${target.qty} of ${target.itemName}?` : "Release"}
      description={<Field label="Reason" error={error}><Input value={reason} maxLength={200} onChange={(e) => setReason(e.target.value)} data-testid="resv-reason" /></Field>}
      confirmLabel="Release"
      pending={release.isPending}
      onConfirm={submit}
    />
  );
}
