"use client";

import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { toast } from "sonner";
import type { ApprovalRuleView, ApprovalSummary } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, Checkbox, ConfirmDialog, DataTable, EmptyState, Field, FilterBar, Input, Pagination, ReportPage, SearchInput, Select, Skeleton, Textarea, formatDate, type TableColumn, type Tint, StatusText } from "@marunthagam/ui";
import { approvalNoteForm, approvalRejectForm, approvalRuleForm, type ApprovalRuleForm } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { applyApiError, problemMessage } from "@/lib/problem";
import { APPROVAL_PAGE_SIZE, useApprovalOptions, useApproval, useApprovals, useApprove, useCancelApproval, useRejectApproval, useSetApprovalRule } from "../queries";

const ANY = "ANY";
/** Setting changes (ADM-19) have no value, a discount is a percent, everything else is money. */
const isSetting = (type: string | undefined) => (type ?? "").startsWith("SETTING_");
/** What a request's value means: rupees for a document, a percent for a discount, units for a stock adjustment; a setting change has none. */
export const valueText = (r: { type?: string; amount?: string }) => (isSetting(r.type) ? "" : r.type === "DISCOUNT" ? `${r.amount}%` : r.type === "STOCK_ADJUSTMENT" ? `${r.amount} units` : `₹${r.amount}`);
const STATUS: Record<string, { label: string; tint: Tint }> = {
  PENDING: { label: "Waiting for a decision", tint: "amber" },
  APPROVED: { label: "Approved", tint: "green" },
  REJECTED: { label: "Rejected", tint: "red" },
  CANCELLED: { label: "Withdrawn", tint: "slate" },
};
const meta = (s: string | undefined) => STATUS[s ?? ""] ?? { label: s ?? "", tint: "slate" as Tint };
const STATUS_OPTIONS = [{ value: ANY, label: "Any status" }, ...Object.entries(STATUS).map(([value, m]) => ({ value, label: m.label }))];

/**
 * Approval workflows (/admin/approvals, /admin/approvals?type=purchase, PLT-19): documents above a value wait here for a second
 * person. A purchase order above the value set for Purchase can't be issued until someone else approves it. Approvers see the
 * waiting requests first, open one and approve or reject it with a reason; discounts, returns, stock adjustments (approving one here does what the adjustment page does) and credit-limit overrides wait here too, and so do changes to sensitive settings (ADM-19); the person who asked can withdraw it. The owner
 * sets, per approval, whether it is on and the value above which it is needed. Needs approval.request.view; deciding needs
 * approval.request.decide; the rules need approval.rule.manage. The API checks every call.
 */
export function ApprovalsScreen({ fixedType }: { fixedType?: string } = {}) {
  const params = useSearchParams();
  const router = useRouter();
  const permissions = usePermissions();
  const options = useApprovalOptions();
  const canView = permissions.has("approval.request.view");
  const denied = !permissions.isPending && !permissions.isError && !canView;
  const type = (fixedType ?? params.get("type") ?? "").toUpperCase();
  const base = fixedType ? "/sales/approvals/" : "/admin/approvals/";
  const [status, setStatus] = useState(ANY);
  const [search, setSearch] = useState("");
  const q = useDebouncedValue(search).trim();
  const [page, setPage] = useState(0);
  const [opened, setOpened] = useState<string | null>(null);
  useEffect(() => setPage(0), [type, status, q]);
  const list = useApprovals(type, status === ANY ? "" : status, q, page, canView);

  if (denied) {
    return (
      <ReportPage eyebrow={fixedType ? "Sales" : "Administration"} title="Approvals">
        <Callout tone="warning">You don&rsquo;t have permission to see approvals. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }
  const types = options.data?.types ?? [];
  const typeOptions = [{ value: ANY, label: "All kinds" }, ...types.map((t) => ({ value: (t.code ?? "").toLowerCase(), label: t.label ?? "" }))];
  const current = types.find((t) => (t.code ?? "") === type);
  const counts = list.data?.counts ?? {};
  const columns: TableColumn<ApprovalSummary>[] = [
    { key: "doc", header: "Document or change", cell: (r) => <Button variant="link" size="sm" className="h-auto p-0 text-left" onClick={() => setOpened(r.id ?? null)} data-testid="approval-open">{r.summary}</Button> },
    { key: "kind", header: "Kind", cell: (r) => r.typeLabel },
    { key: "amount", header: "Value", numeric: true, cell: (r) => <span className="tabular-nums">{valueText(r)}</span> },
    { key: "by", header: "Asked by", cell: (r) => r.requestedBy ?? "" },
    { key: "on", header: "Asked", cell: (r) => formatDate((r.requestedAt ?? "").slice(0, 10)) },
    { key: "status", header: "Status", cell: (r) => <StatusText tint={meta(r.status).tint}>{meta(r.status).label}</StatusText> },
  ];
  const rules = options.data?.rules ?? [];

  return (
    <ReportPage
      eyebrow={fixedType ? "Sales" : "Administration"}
      title={current ? `${current.label} approvals` : "Approvals"}
      description="Documents above a set value, and changes to sensitive settings, wait here for a second person to approve them."
      filters={
        <FilterBar onClear={() => { setStatus(ANY); setSearch(""); router.replace(base); }} canClear={status !== ANY || Boolean(search) || (Boolean(type) && !fixedType)} data-testid="approval-filters">
          <SearchInput value={search} onChange={setSearch} placeholder="Search by document or details" label="Search approvals" data-testid="approval-search" />
          {!fixedType && <Select value={type ? type.toLowerCase() : ANY} onValueChange={(v) => router.replace(v === ANY ? base : `${base}?type=${v}`)} options={typeOptions} aria-label="Kind" />}
          <Select value={status} onValueChange={setStatus} options={STATUS_OPTIONS} aria-label="Status" />
        </FilterBar>
      }
    >
      {(counts.PENDING ?? 0) > 0 && (
        <Callout tone="info" data-testid="approval-pending-note">
          {counts.PENDING} {counts.PENDING === 1 ? "request is" : "requests are"} waiting for a decision.
        </Callout>
      )}
      {list.isError ? (
        <Callout tone="critical">{problemMessage(list.error, "Couldn’t load the approvals.")}</Callout>
      ) : list.isPending ? (
        <Skeleton className="h-40" />
      ) : (list.data?.items ?? []).length === 0 ? (
        <EmptyState title={q || status !== ANY ? "No request matches." : "Nothing is waiting for approval."} />
      ) : (
        <DataTable label="Approval requests" emptyTitle="No requests." rows={list.data?.items ?? []} getKey={(r) => r.id ?? ""} columns={columns} data-testid="approval-list" />
      )}
      <Pagination page={page} size={APPROVAL_PAGE_SIZE} totalItems={list.data?.totalItems ?? 0} totalPages={list.data?.totalPages ?? 0} onPageChange={setPage} busy={list.isFetching} noun="requests" />
      {rules.length > 0 && (
        <section className="flex flex-col gap-3" aria-labelledby="approval-rules-heading" data-testid="approval-rules">
          <h2 id="approval-rules-heading" className="text-[14px] font-semibold text-ink">When an approval is needed</h2>
          {rules.map((r) => (
            <RuleCard key={r.type} rule={r} canManage={options.data?.canManageRules ?? false} />
          ))}
        </section>
      )}
      <FormSheet open={opened !== null} title="Approval request" onClose={() => setOpened(null)}>
        {opened && <ApprovalDetail id={opened} />}
      </FormSheet>
    </ReportPage>
  );
}

/** One rule: on or off, the value above which it is needed, and whether the person who asked may decide it. */
function RuleCard({ rule, canManage }: { rule: ApprovalRuleView; canManage: boolean }) {
  const save = useSetApprovalRule();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<ApprovalRuleForm>({ resolver: zodResolver(approvalRuleForm), values: { enabled: rule.enabled ?? false, threshold: rule.threshold ?? "0", allowSelfApproval: rule.allowSelfApproval ?? false } });
  const { errors, isSubmitting, isDirty } = form.formState;
  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await save.mutateAsync({ type: rule.type ?? "", version: rule.version ?? 0, body: { enabled: v.enabled, threshold: v.threshold, allowSelfApproval: v.allowSelfApproval } });
      toast.success("Approval rule saved.");
    } catch (e) {
      setFormError(applyApiError(e, form.setError, { APPROVAL_THRESHOLD_INVALID: "threshold" }) ?? problemMessage(e, "Couldn’t save the rule."));
    }
  });
  return (
    <Card className="p-4" data-testid="approval-rule">
      <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <p className="text-[14px] font-medium text-ink">{rule.label}</p>
          <Badge tint={rule.enabled ? "green" : "slate"}>{rule.enabled ? "On" : "Off"}</Badge>
        </div>
        {formError && <Callout tone="critical">{formError}</Callout>}
        <div className="grid gap-4 md:grid-cols-2">
          {rule.amountBased ? (
            <Field label="Needed above" hint="A document worth more than this needs a second person." error={errors.threshold?.message}>
              <Input prefix="₹" inputMode="decimal" disabled={!canManage} data-testid="rule-threshold" {...form.register("threshold")} />
            </Field>
          ) : (
            <p className="text-[13px] text-ink-3">Every change is sent for approval. Once approved, the person saves the same change again.</p>
          )}
          <div className="flex flex-col gap-2 pt-6">
            <label className="flex cursor-pointer items-center gap-2 text-[13.5px] text-ink">
              <Controller control={form.control} name="enabled" render={({ field }) => <Checkbox checked={field.value} onChange={(e) => field.onChange(e.target.checked)} disabled={!canManage} data-testid="rule-enabled" />} />
              Require approval
            </label>
            <label className="flex cursor-pointer items-center gap-2 text-[13.5px] text-ink">
              <Controller control={form.control} name="allowSelfApproval" render={({ field }) => <Checkbox checked={field.value} onChange={(e) => field.onChange(e.target.checked)} disabled={!canManage} />} />
              The person who asked may approve it too
            </label>
          </div>
        </div>
        {canManage && (
          <div className="flex justify-end">
            <Button type="submit" size="sm" loading={isSubmitting} disabled={!isDirty} data-testid="rule-save">Save</Button>
          </div>
        )}
      </form>
    </Card>
  );
}

/** One request (also the phone overview, MOB-01): what it is, who asked, and the choices open to this person. */
export function ApprovalDetail({ id }: { id: string }) {
  const q = useApproval(id);
  const approve = useApprove();
  const reject = useRejectApproval();
  const cancel = useCancelApproval();
  const [mode, setMode] = useState<"reject" | "cancel" | null>(null);
  const [note, setNote] = useState("");
  const [noteError, setNoteError] = useState<string | undefined>();
  const [error, setError] = useState<string | null>(null);
  const d = q.data;
  if (q.isError) return <Callout tone="critical">{problemMessage(q.error, "Couldn’t load this request.")}</Callout>;
  if (!d) return <Skeleton className="h-40" />;
  const m = meta(d.status);
  const version = d.version ?? 0;

  const doApprove = () => {
    setError(null);
    approve.mutate({ id, version, note: "" }, { onSuccess: () => toast.success("Approved."), onError: (e) => setError(problemMessage(e, "Couldn’t approve this request.")) });
  };
  const doConfirm = () => {
    const check = (mode === "reject" ? approvalRejectForm : approvalNoteForm).safeParse({ note });
    if (!check.success) return setNoteError(check.error.issues[0]?.message);
    const done = { onSuccess: () => { toast.success(mode === "reject" ? "Rejected." : "Withdrawn."); setMode(null); setNote(""); }, onError: (e: unknown) => setNoteError(problemMessage(e, "Couldn’t save your answer.")) };
    (mode === "reject" ? reject : cancel).mutate({ id, version, note: check.data.note }, done);
  };

  return (
    <div className="flex flex-col gap-4" data-testid="approval-detail">
      <div className="flex flex-wrap items-center gap-2">
        <StatusText tint={m.tint}>{m.label}</StatusText>
        <span className="text-[13px] text-ink-3">{d.typeLabel}</span>
      </div>
      <p className="text-[14px] text-ink">{d.summary}</p>
      <dl className="grid grid-cols-2 gap-x-4 gap-y-1 text-[13px]">
        {!isSetting(d.type) && (<><dt className="text-ink-3">Value</dt><dd className="tabular-nums text-ink">{valueText(d)}</dd></>)}
        <dt className="text-ink-3">Asked by</dt><dd className="text-ink">{d.requestedBy}</dd>
        <dt className="text-ink-3">Asked on</dt><dd className="text-ink">{formatDate((d.requestedAt ?? "").slice(0, 10))}</dd>
        {d.decidedBy && (<><dt className="text-ink-3">Decided by</dt><dd className="text-ink">{d.decidedBy}</dd></>)}
        {d.decisionNote && (<><dt className="text-ink-3">Note</dt><dd className="text-ink" data-testid="approval-note">{d.decisionNote}</dd></>)}
      </dl>
      {error && <Callout tone="critical">{error}</Callout>}
      {d.status === "PENDING" && (
        <div className="flex flex-wrap justify-end gap-2">
          <Button variant="ghost" onClick={() => { setNote(""); setNoteError(undefined); setMode("cancel"); }} data-testid="approval-cancel">Withdraw</Button>
          {d.canDecide ? (
            <>
              <Button variant="outline" onClick={() => { setNote(""); setNoteError(undefined); setMode("reject"); }} data-testid="approval-reject">Reject</Button>
              <Button onClick={doApprove} loading={approve.isPending} data-testid="approval-approve">Approve</Button>
            </>
          ) : (
            <p className="basis-full text-right text-[12.5px] text-ink-3">Someone else has to decide this request.</p>
          )}
        </div>
      )}
      <ConfirmDialog
        open={mode !== null}
        onOpenChange={(o) => !o && setMode(null)}
        title={mode === "reject" ? "Reject this request?" : "Withdraw this request?"}
        description={<span className="flex flex-col gap-2"><span>{mode === "reject" ? "The document stays as it is. Give the reason." : "Nobody needs to decide it any more."}</span><Field label={mode === "reject" ? "Reason" : "Note (optional)"} error={noteError}><Textarea rows={2} value={note} onChange={(e) => setNote(e.target.value)} data-testid="approval-reason" /></Field></span>}
        confirmLabel={mode === "reject" ? "Reject" : "Withdraw"}
        pending={reject.isPending || cancel.isPending}
        onConfirm={doConfirm}
      />
    </div>
  );
}
