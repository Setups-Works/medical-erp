"use client";

import { Fragment, useState } from "react";
import { toast } from "sonner";
import type { CashShiftReport, CashShiftSummary } from "@marunthagam/api-client";
import { Badge, Button, Callout, ConfirmDialog, DataList, Field, Input, Pagination, ReportPage, Segmented, Select, Skeleton, Textarea, formatInstantInZone, formatMoney, type DataColumn } from "@marunthagam/ui";
import { closeShiftForm, openShiftForm } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { SHIFT_PAGE_SIZE, useCloseShift, useCurrentShift, useOpenShift, useShift, useShiftOptions, useShifts } from "../queries";
import { useDocEyebrow } from "@/features/branches/useDocEyebrow";

const ANY = "ALL";
const ZONE = "Asia/Kolkata";
export const when = (iso: string | undefined) => formatInstantInZone(iso, ZONE);
/** Rupees text ("1348.00") to paise, exactly. */
const paise = (v: string | undefined) => {
  const [r = "0", p = ""] = (v ?? "0").split(".");
  return BigInt(r) * 100n + BigInt((p + "00").slice(0, 2));
};
const rupees = (p: bigint) => `${p < 0n ? "-" : ""}${(p < 0n ? -p : p) / 100n}.${String((p < 0n ? -p : p) % 100n).padStart(2, "0")}`;

/**
 * Counter closing (/sales/counter-closing, POS-14): open a shift at the counter with a float, watch what the bills bring in, and close it by
 * counting the cash by denomination. The screen shows the expected cash and the difference as you count; a difference needs a note. A closed
 * shift is a frozen day-end report (bills, sales, per tender, expected, counted). One open shift per counter. The API checks every call.
 */
export function CounterClosingScreen() {
  const permissions = usePermissions();
  const eyebrow = useDocEyebrow("Sales");
  const options = useShiftOptions();
  const denied = !permissions.isPending && !permissions.isError && !permissions.has("sales.shift.view");
  const [branch, setBranch] = useState("");
  const [status, setStatus] = useState(ANY);
  const [page, setPage] = useState(0);
  const [openedId, setOpenedId] = useState<string | null>(null);
  const [closing, setClosing] = useState(false);
  const branches = options.data?.branches ?? [];
  const branchId = branch || (branches.length === 1 ? (branches[0]?.id ?? "") : "");
  const current = useCurrentShift(branchId);
  const list = useShifts({ status: status === ANY ? undefined : status, branchId: undefined }, page, !denied);
  const header = { eyebrow, title: "Counter closing", };
  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see counter shifts. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }
  const canManage = options.data?.canManage ?? false;
  const columns: DataColumn<CashShiftSummary>[] = [
    { id: "opened", header: "Opened", track: "minmax(0,1.3fr)", cell: (r) => <Button variant="link" size="sm" className="h-auto p-0" onClick={() => setOpenedId(r.id ?? null)} data-testid="shift-open-report">{when(r.openedAt)}</Button> },
    { id: "branch", header: "Counter", track: "minmax(0,1fr)", className: "truncate text-ink-2", cell: (r) => r.branchName },
    { id: "float", header: "Float", track: "110px", className: "text-right tabular-nums text-ink-2", cell: (r) => formatMoney(r.openingFloat) },
    { id: "expected", header: "Expected", track: "110px", className: "text-right tabular-nums", cell: (r) => (r.expectedCash ? formatMoney(r.expectedCash) : "–") },
    { id: "counted", header: "Counted", track: "110px", className: "text-right tabular-nums", cell: (r) => (r.countedCash ? formatMoney(r.countedCash) : "–") },
    { id: "var", header: "Difference", track: "110px", className: "text-right tabular-nums", cell: (r) => (r.variance == null ? "–" : <span className={r.variance === "0.00" ? "text-ink-2" : "text-critical"}>{formatMoney(r.variance)}</span>) },
    { id: "status", header: "", track: "90px", cell: (r) => <Badge tint={r.status === "OPEN" ? "green" : "slate"}>{r.status === "OPEN" ? "Open" : "Closed"}</Badge> },
  ];
  const stacked = (r: CashShiftSummary) => (
    <>
      <span className="flex items-center gap-2"><Button variant="link" size="sm" className="h-auto p-0" onClick={() => setOpenedId(r.id ?? null)}>{when(r.openedAt)}</Button><Badge tint={r.status === "OPEN" ? "green" : "slate"}>{r.status === "OPEN" ? "Open" : "Closed"}</Badge></span>
      <span className="text-[12.5px] text-ink-2">{r.branchName} · float {formatMoney(r.openingFloat)}</span>
      {r.countedCash && <span className="text-[12px] tabular-nums text-ink-3">expected {formatMoney(r.expectedCash)}, counted {formatMoney(r.countedCash)}, difference {formatMoney(r.variance)}</span>}
    </>
  );
  return (
    <>
      <ReportPage {...header}>
        <section className="flex flex-col gap-3 rounded-card p-4 shadow-[inset_0_0_0_1px_var(--line)]" data-testid="shift-now">
          {branches.length > 1 && (
            <Field label="Counter">
              <Select value={branchId} onValueChange={setBranch} options={branches.map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))} placeholder="Choose the counter" className="sm:w-64" data-testid="shift-branch" />
            </Field>
          )}
          {!branchId ? (
            <p className="text-[13px] text-ink-3">Choose a counter to see its shift.</p>
          ) : current.isPending ? (
            <Skeleton className="h-24" />
          ) : current.isError ? (
            <Callout tone="critical">{problemMessage(current.error, "Couldn’t load the shift.")}</Callout>
          ) : current.data ? (
            <OpenShift shift={current.data} canManage={canManage} onClose={() => setClosing(true)} />
          ) : canManage ? (
            <OpenForm branchId={branchId} />
          ) : (
            <p className="text-[13px] text-ink-3" data-testid="shift-none">No shift is open at this counter.</p>
          )}
        </section>
        <div className="mt-6 flex flex-col gap-2">
          <h2 className="text-[15px] font-medium text-ink">Earlier shifts</h2>
          <Segmented aria-label="Status" value={status} onValueChange={(v) => { setStatus(v); setPage(0); }} options={[{ value: ANY, label: "All" }, { value: "OPEN", label: "Open" }, { value: "CLOSED", label: "Closed" }]} />
          {list.isError ? (
            <Callout tone="critical">{problemMessage(list.error, "Couldn’t load the shifts.")}</Callout>
          ) : (
            <DataList items={list.data?.items ?? []} getKey={(r) => r.id ?? ""} columns={columns} stacked={stacked} loading={list.isPending} emptyTitle="No shifts yet." data-testid="shift-list" />
          )}
          <Pagination page={page} size={SHIFT_PAGE_SIZE} totalItems={list.data?.totalItems ?? 0} totalPages={list.data?.totalPages ?? 0} onPageChange={setPage} busy={list.isFetching} noun="shifts" />
        </div>
      </ReportPage>
      <FormSheet open={openedId !== null} title="Day-end report" onClose={() => setOpenedId(null)}>
        {openedId && <ReportView id={openedId} />}
      </FormSheet>
      <FormSheet open={closing && Boolean(current.data)} title="Close the shift" onClose={() => setClosing(false)}>
        {current.data && <CloseForm shift={current.data} onDone={(id) => { setClosing(false); setOpenedId(id); }} />}
      </FormSheet>
    </>
  );
}

function OpenForm({ branchId }: { branchId: string }) {
  const open = useOpenShift();
  const key = useIdempotencyKey();
  const [value, setValue] = useState("");
  const [error, setError] = useState<string | undefined>();
  const submit = () => {
    const check = openShiftForm.safeParse({ branchId, openingFloat: value });
    if (!check.success) return setError(check.error.issues[0]?.message);
    setError(undefined);
    open.mutate({ branchId, openingFloat: value.trim(), key: key.get() }, { onSuccess: () => { key.reset(); setValue(""); toast.success("Shift opened."); }, onError: (e) => setError(problemMessage(e, "Couldn’t open the shift.")) });
  };
  return (
    <div className="flex flex-col gap-3 sm:max-w-sm" data-testid="shift-open-form">
      <p className="text-[13px] text-ink-2">No shift is open at this counter.</p>
      <Field label="Opening cash (float)" error={error} required>
        <Input inputMode="decimal" value={value} onChange={(e) => setValue(e.target.value)} onKeyDown={(e) => e.key === "Enter" && submit()} data-testid="shift-float" />
      </Field>
      <div><Button onClick={submit} loading={open.isPending} data-testid="shift-open">Open the shift</Button></div>
    </div>
  );
}

export function Figures({ r }: { r: CashShiftReport }) {
  // Only worth a line each once the branch names its machines, so each can be checked against its own slip.
  const machines = (r.cardMachines ?? []).some((m) => m.name) ? r.cardMachines! : [];
  return (
    <dl className="grid grid-cols-[1fr_auto] gap-x-6 gap-y-1 text-[13px] tabular-nums" data-testid="shift-figures">
      <dt className="text-ink-3">Opening float</dt><dd className="text-right">{formatMoney(r.openingFloat)}</dd>
      <dt className="text-ink-3">Bills</dt><dd className="text-right">{r.bills}</dd>
      <dt className="text-ink-3">Sales</dt><dd className="text-right">{formatMoney(r.salesTotal)}</dd>
      {(r.tenders ?? []).map((t) => (<><dt key={`${t.tender}-l`} className="pl-3 text-ink-3">{t.label}</dt><dd key={`${t.tender}-v`} className="text-right">{formatMoney(t.amount)}</dd>{t.tender === "CARD" && machines.map((m) => (<Fragment key={m.name ?? "none"}><dt className="pl-6 text-ink-3">{m.name ?? "Machine not recorded"}</dt><dd className="text-right text-ink-3" data-testid="shift-machine">{formatMoney(m.amount)}</dd></Fragment>))}</>))}
      {r.voucherCash && Number(r.voucherCash) !== 0 && (<><dt className="text-ink-3">Cash for gift vouchers</dt><dd className="text-right" data-testid="shift-vouchers">{formatMoney(r.voucherCash)}</dd></>)}
      {r.cashRefunds && Number(r.cashRefunds) > 0 && (<><dt className="text-ink-3">Cash refunds paid out</dt><dd className="text-right" data-testid="shift-refunds">&minus;{formatMoney(r.cashRefunds)}</dd></>)}
      <dt className="font-medium text-ink">Expected cash</dt><dd className="text-right font-medium text-ink" data-testid="shift-expected">{formatMoney(r.expectedCash)}</dd>
    </dl>
  );
}

function OpenShift({ shift, canManage, onClose }: { shift: CashShiftReport; canManage: boolean; onClose: () => void }) {
  return (
    <div className="flex flex-col gap-3" data-testid="shift-current">
      <div className="flex flex-wrap items-center gap-2"><Badge tint="green">Open</Badge><span className="text-[13px] text-ink-3">since {when(shift.openedAt)}</span></div>
      <Figures r={shift} />
      {canManage && <div><Button onClick={onClose} data-testid="shift-close">Count the cash and close</Button></div>}
    </div>
  );
}

/** Count the drawer by denomination: the total, the expected cash and the difference update as you type; a difference needs a note. */
function CloseForm({ shift, onDone }: { shift: CashShiftReport; onDone: (id: string) => void }) {
  const options = useShiftOptions();
  const close = useCloseShift();
  const [counts, setCounts] = useState<Record<string, string>>({});
  const [note, setNote] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [confirming, setConfirming] = useState(false);
  const denominations = options.data?.denominations ?? [];
  const countedPaise = denominations.reduce((n, d) => n + BigInt(d.value ?? 0) * BigInt(/^\d{1,7}$/.test(counts[String(d.value)] ?? "") ? counts[String(d.value)]! : "0") * 100n, 0n);
  const diff = countedPaise - paise(shift.expectedCash);
  const submit = () => {
    const check = closeShiftForm.safeParse({ counts, note });
    if (!check.success) {
      setErrors(Object.fromEntries(check.error.issues.map((i) => [i.path.slice(1).join(".") || "note", i.message])));
      return;
    }
    setErrors({});
    if (diff !== 0n && note.trim().length < 3) return setErrors({ note: "The cash doesn’t match. Write a note to explain it." });
    close.mutate(
      { id: shift.id ?? "", version: shift.version ?? 0, counts: denominations.filter((d) => (counts[String(d.value)] ?? "") !== "").map((d) => ({ denomination: d.value ?? 0, count: Number(counts[String(d.value)]) })), note: note.trim() || undefined },
      { onSuccess: (r) => { toast.success("Shift closed."); setConfirming(false); onDone(r.id ?? ""); }, onError: (e) => { setConfirming(false); setError(problemMessage(e, "Couldn’t close the shift.")); } },
    );
  };
  return (
    <div className="flex flex-col gap-4" data-testid="shift-close-form">
      {error && <Callout tone="critical" data-testid="shift-error">{error}</Callout>}
      <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]">
        {denominations.map((d) => (
          <li key={d.value} className="grid grid-cols-[1fr_6rem_6rem] items-center gap-3 px-3 py-2 text-[13px]">
            <span className="text-ink">{d.label}</span>
            <Input inputMode="numeric" className="text-right tabular-nums" aria-label={`Count of ${d.label}`} placeholder="0" value={counts[String(d.value)] ?? ""} onChange={(e) => setCounts((c) => ({ ...c, [String(d.value)]: e.target.value }))} data-testid="shift-count" />
            <span className="text-right tabular-nums text-ink-3">{formatMoney(String(BigInt(d.value ?? 0) * BigInt(/^\d{1,7}$/.test(counts[String(d.value)] ?? "") ? counts[String(d.value)]! : "0")))}</span>
            {errors[String(d.value)] && <span className="col-span-3 text-[12px] text-critical">{errors[String(d.value)]}</span>}
          </li>
        ))}
      </ul>
      <dl className="grid grid-cols-[1fr_auto] gap-x-6 gap-y-1 text-[13px] tabular-nums">
        <dt className="text-ink-3">Counted</dt><dd className="text-right" data-testid="shift-counted">{formatMoney(rupees(countedPaise))}</dd>
        <dt className="text-ink-3">Expected</dt><dd className="text-right">{formatMoney(shift.expectedCash)}</dd>
        <dt className="font-medium text-ink">Difference</dt><dd className={`text-right font-medium ${diff === 0n ? "text-ink" : "text-critical"}`} data-testid="shift-diff">{formatMoney(rupees(diff))}</dd>
      </dl>
      <Field label="Note" hint={diff === 0n ? "Optional." : "Needed: the cash doesn’t match."} error={errors.note}>
        <Textarea rows={2} maxLength={options.data?.noteMaxLength ?? 200} value={note} onChange={(e) => setNote(e.target.value)} data-testid="shift-note" />
      </Field>
      <div className="flex justify-end"><Button onClick={() => (diff !== 0n && note.trim().length < 3 ? submit() : setConfirming(true))} data-testid="shift-close-submit">Close the shift</Button></div>
      <ConfirmDialog open={confirming} onOpenChange={setConfirming} title="Close this shift?" description={`Counted ${formatMoney(rupees(countedPaise))} against ${formatMoney(shift.expectedCash)} expected. A closed shift can't be changed.`} confirmLabel="Close the shift" pending={close.isPending} onConfirm={submit} />
    </div>
  );
}

/** The day-end report of one shift: live while open, frozen once closed. */
function ReportView({ id }: { id: string }) {
  const q = useShift(id);
  const r = q.data;
  if (q.isError) return <Callout tone="critical">{problemMessage(q.error, "Couldn’t open this report.")}</Callout>;
  if (!r) return <Skeleton className="h-48" />;
  return (
    <div className="flex flex-col gap-4" data-testid="shift-report">
      <div className="flex flex-wrap items-center gap-2"><Badge tint={r.live ? "green" : "slate"}>{r.live ? "Open (live)" : "Closed"}</Badge><span className="text-[13px] text-ink-3">{`${r.branchName}, ${when(r.openedAt)}${r.closedAt ? ` to ${when(r.closedAt)}` : ""}`}</span></div>
      <Figures r={r} />
      {!r.live && (
        <>
          <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]">
            {(r.counts ?? []).filter((c) => (c.notes ?? 0) > 0).map((c) => (<li key={c.denomination} className="flex justify-between px-3 py-1.5 text-[13px] tabular-nums"><span>{c.denomination} × {c.notes}</span><span>{formatMoney(c.amount)}</span></li>))}
          </ul>
          <dl className="grid grid-cols-[1fr_auto] gap-x-6 gap-y-1 text-[13px] tabular-nums">
            <dt className="text-ink-3">Counted</dt><dd className="text-right">{formatMoney(r.countedCash)}</dd>
            <dt className="font-medium text-ink">Difference</dt><dd className={`text-right font-medium ${r.variance === "0.00" ? "text-ink" : "text-critical"}`} data-testid="shift-report-diff">{formatMoney(r.variance)}</dd>
          </dl>
          {r.closeNote && <p className="text-[13px] text-ink-2">{r.closeNote}</p>}
        </>
      )}
      <div className="flex justify-end"><Button variant="outline" onClick={() => window.print()}>Print</Button></div>
    </div>
  );
}
