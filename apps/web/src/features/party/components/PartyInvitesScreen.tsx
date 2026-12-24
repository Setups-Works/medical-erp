"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { toast } from "sonner";
import type { PartyRegistrationSummary } from "@marunthagam/api-client";
import { Badge, Button, Callout, ConfirmDialog, DataTable, Dialog, DialogContent, EmptyState, Field, FilterBar, Input, Pagination, ReportPage, SearchInput, Select, Skeleton, Textarea, formatDate, type Tint, type TableColumn } from "@marunthagam/ui";
import { registrationLinkForm, registrationReasonForm, type RegistrationLinkForm } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { applyApiError, problemMessage } from "@/lib/problem";
import { REGISTRATION_PAGE_SIZE, useApproveRegistration, useCreateRegistration, useRegistration, useRegistrations, useRegistrationOptions, useRejectRegistration, useRevokeRegistration } from "../registrationQueries";
import { customerHref } from "../utils";

const ANY = "ANY";
const STATUS: Record<string, { label: string; tint: Tint; hint: string }> = {
  SENT: { label: "Waiting for the party", tint: "blue", hint: "The link was made; nothing has been submitted." },
  PENDING: { label: "Needs your review", tint: "amber", hint: "The party submitted its details." },
  APPROVED: { label: "Approved", tint: "green", hint: "The customer was added." },
  REJECTED: { label: "Rejected", tint: "red", hint: "" },
  REVOKED: { label: "Switched off", tint: "slate", hint: "" },
  EXPIRED: { label: "Expired", tint: "slate", hint: "The link ran out before it was used." },
};
const meta = (s: string | undefined) => STATUS[s ?? ""] ?? { label: s ?? "", tint: "slate" as Tint, hint: "" };
const STATUS_OPTIONS = [{ value: ANY, label: "Any status" }, ...Object.entries(STATUS).map(([value, m]) => ({ value, label: m.label }))];

/**
 * Party registration links (/masters/parties/invite, PTY-33): staff make a link for a retailer or customer (copied or
 * emailed), the party fills its GSTIN, licences, addresses and contacts, and the submission waits here until staff approve it
 * (the customer is then added through Add customer) or reject it with a reason. Needs party.registration.view; making,
 * approving, rejecting and switching off need .manage (approving also party.customer.create). The API checks every call.
 */
export function PartyInvitesScreen() {
  const permissions = usePermissions();
  const options = useRegistrationOptions();
  const canView = permissions.has("party.registration.view");
  const denied = !permissions.isPending && !permissions.isError && !canView;
  const [status, setStatus] = useState(ANY);
  const [search, setSearch] = useState("");
  const q = useDebouncedValue(search).trim();
  const [page, setPage] = useState(0);
  const [opened, setOpened] = useState<string | null>(null);
  const [creating, setCreating] = useState(false);
  useEffect(() => setPage(0), [status, q]);
  const list = useRegistrations(status === ANY ? "" : status, q, page, canView);

  if (denied) {
    return (
      <ReportPage eyebrow="Masters" title="Registration links">
        <Callout tone="warning">You don&rsquo;t have permission to see registration links. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }
  const counts = list.data?.counts ?? {};
  const columns: TableColumn<PartyRegistrationSummary>[] = [
    { key: "who", header: "For", cell: (r) => <Button variant="link" size="sm" className="h-auto p-0" onClick={() => setOpened(r.id ?? null)} data-testid="registration-open">{r.submittedName || r.recipientName}</Button> },
    { key: "gstin", header: "GSTIN", cell: (r) => <span className="font-mono text-[12.5px]">{r.submittedGstin ?? ""}</span> },
    { key: "made", header: "Sent", cell: (r) => formatDate((r.createdAt ?? "").slice(0, 10)) },
    { key: "sub", header: "Submitted", cell: (r) => (r.submittedAt ? formatDate(r.submittedAt.slice(0, 10)) : "") },
    { key: "status", header: "Status", cell: (r) => <Badge tint={meta(r.status).tint}>{meta(r.status).label}</Badge> },
  ];

  return (
    <ReportPage
      eyebrow="Masters"
      title="Registration links"
      description="Send a retailer or customer a link to fill in their own details. You check and approve them before they are added."
      actions={options.data?.canManage ? <Button onClick={() => setCreating(true)} data-testid="new-link">New link</Button> : undefined}
      filters={
        <FilterBar onClear={() => { setStatus(ANY); setSearch(""); }} canClear={status !== ANY || Boolean(search)} data-testid="registration-filters">
          <SearchInput value={search} onChange={setSearch} placeholder="Search by name or GSTIN" label="Search links" data-testid="registration-search" />
          <Select value={status} onValueChange={setStatus} options={STATUS_OPTIONS} aria-label="Status" />
        </FilterBar>
      }
    >
      {(counts.PENDING ?? 0) > 0 && (
        <Callout tone="info" data-testid="registration-pending-note">
          {counts.PENDING} {counts.PENDING === 1 ? "registration needs" : "registrations need"} your review.
        </Callout>
      )}
      {list.isError ? (
        <Callout tone="critical">{problemMessage(list.error, "Couldn’t load the links.")}</Callout>
      ) : list.isPending ? (
        <Skeleton className="h-40" />
      ) : (list.data?.items ?? []).length === 0 ? (
        <EmptyState title={q || status !== ANY ? "No link matches." : "No links yet."} />
      ) : (
        <DataTable label="Registration links" emptyTitle="No links." rows={list.data?.items ?? []} getKey={(r) => r.id ?? ""} columns={columns} data-testid="registration-list" />
      )}
      <Pagination page={page} size={REGISTRATION_PAGE_SIZE} totalItems={list.data?.totalItems ?? 0} totalPages={list.data?.totalPages ?? 0} onPageChange={setPage} busy={list.isFetching} noun="links" />
      <NewLinkDialog open={creating} onClose={() => setCreating(false)} kinds={(options.data?.kinds ?? []).map((k) => ({ value: k.code ?? "", label: k.label ?? "" }))} emailAvailable={options.data?.emailAvailable ?? false} ttlDays={options.data?.ttlDays ?? 14} />
      <FormSheet open={opened !== null} title="Registration" onClose={() => setOpened(null)}>
        {opened && <RegistrationDetail id={opened} canManage={options.data?.canManage ?? false} canApprove={options.data?.canApprove ?? false} />}
      </FormSheet>
    </ReportPage>
  );
}

const API_FIELDS = { PARTY_REGISTRATION_EMAIL_INVALID: "recipientEmail", PARTY_REGISTRATION_KIND_INVALID: "kind" } as const;

/** Makes a link. The link itself is shown here once with a Copy button; it is also emailed when an address was given. */
function NewLinkDialog({ open, onClose, kinds, emailAvailable, ttlDays }: { open: boolean; onClose: () => void; kinds: { value: string; label: string }[]; emailAvailable: boolean; ttlDays: number }) {
  const create = useCreateRegistration();
  const [formError, setFormError] = useState<string | null>(null);
  const [made, setMade] = useState<{ link: string; emailed: boolean } | null>(null);
  const form = useForm<RegistrationLinkForm>({ resolver: zodResolver(registrationLinkForm), defaultValues: { recipientName: "", recipientEmail: "", kind: "", note: "" } });
  const { errors, isSubmitting } = form.formState;
  const close = () => {
    form.reset();
    setMade(null);
    setFormError(null);
    onClose();
  };
  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      const res = await create.mutateAsync({ recipientName: v.recipientName, recipientEmail: v.recipientEmail || undefined, kind: v.kind || undefined, note: v.note || undefined });
      setMade({ link: res.link ?? "", emailed: Boolean(res.emailed) });
    } catch (e) {
      setFormError(applyApiError(e, form.setError, API_FIELDS) ?? problemMessage(e, "Couldn’t make the link."));
    }
  });
  return (
    <Dialog open={open} onOpenChange={(o) => !o && close()}>
      <DialogContent title="New registration link" description={`The party opens the link, fills in its details and sends them. The link works for ${ttlDays} days and once.`}>
        {made ? (
          <div className="flex flex-col gap-3" data-testid="link-made">
            <Callout tone="success">{made.emailed ? "The link was emailed. " : ""}Copy it now: for safety it isn&rsquo;t shown again.</Callout>
            <Input readOnly value={made.link} aria-label="Registration link" className="font-mono text-[12px]" data-testid="link-value" onFocus={(e) => e.currentTarget.select()} />
            <div className="flex justify-end gap-2">
              <Button variant="outline" onClick={() => void navigator.clipboard?.writeText(made.link).then(() => toast.success("Link copied."))} data-testid="link-copy">Copy link</Button>
              <Button onClick={close}>Done</Button>
            </div>
          </div>
        ) : (
          <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3" data-testid="link-form">
            {formError && <Callout tone="critical">{formError}</Callout>}
            <Field label="Who is it for?" error={errors.recipientName?.message} required>
              <Input autoComplete="off" data-testid="link-name" {...form.register("recipientName")} />
            </Field>
            <Field label="Email" hint={emailAvailable ? "Optional: we email them the link." : "Optional. Email isn't set up here, so copy the link and send it yourself."} error={errors.recipientEmail?.message}>
              <Input type="email" inputMode="email" data-testid="link-email" {...form.register("recipientEmail")} />
            </Field>
            <Field label="Customer type" hint="Optional: fixes the type so they don't choose." error={errors.kind?.message}>
              <Controller control={form.control} name="kind" render={({ field }) => <Select ref={field.ref} value={field.value || "ANY"} onValueChange={(v) => field.onChange(v === "ANY" ? "" : v)} options={[{ value: "ANY", label: "They choose" }, ...kinds]} data-testid="link-kind" />} />
            </Field>
            <Field label="Note for your team" hint="Optional. The party doesn't see it." error={errors.note?.message}>
              <Textarea rows={2} {...form.register("note")} />
            </Field>
            <div className="flex justify-end gap-2">
              <Button type="button" variant="outline" onClick={close}>Cancel</Button>
              <Button type="submit" loading={isSubmitting} data-testid="link-save">Make the link</Button>
            </div>
          </form>
        )}
      </DialogContent>
    </Dialog>
  );
}

/** One registration: who it is for, what the party submitted, and the staff's choices. */
function RegistrationDetail({ id, canManage, canApprove }: { id: string; canManage: boolean; canApprove: boolean }) {
  const q = useRegistration(id);
  const approve = useApproveRegistration();
  const revoke = useRevokeRegistration();
  const reject = useRejectRegistration();
  const [rejecting, setRejecting] = useState(false);
  const [revoking, setRevoking] = useState(false);
  const [reason, setReason] = useState("");
  const [reasonError, setReasonError] = useState<string | undefined>();
  const [error, setError] = useState<string | null>(null);
  const d = q.data;
  if (q.isError) return <Callout tone="critical">{problemMessage(q.error, "Couldn’t load this registration.")}</Callout>;
  if (!d) return <Skeleton className="h-48" />;
  const m = meta(d.status);
  const s = d.submitted;
  const version = d.version ?? 0;

  const doApprove = () => {
    setError(null);
    approve.mutate({ id, version }, { onSuccess: () => toast.success("Approved. The customer was added."), onError: (e) => setError(problemMessage(e, "Couldn’t approve this registration.")) });
  };
  const doReject = () => {
    const check = registrationReasonForm.safeParse({ reason });
    if (!check.success) return setReasonError(check.error.issues[0]?.message);
    reject.mutate({ id, version, reason: check.data.reason }, { onSuccess: () => { toast.success("Rejected."); setRejecting(false); setReason(""); }, onError: (e) => setReasonError(problemMessage(e, "Couldn’t reject this registration.")) });
  };

  return (
    <div className="flex flex-col gap-4" data-testid="registration-detail">
      <div className="flex flex-wrap items-center gap-2">
        <Badge tint={m.tint}>{m.label}</Badge>
        <span className="text-[13px] text-ink-3">{`For ${d.recipientName}${d.recipientEmail ? `, ${d.recipientEmail}` : ""}`}</span>
      </div>
      {d.note && <p className="text-[13px] text-ink-3">{d.note}</p>}
      {error && <Callout tone="critical" data-testid="registration-error">{error}</Callout>}
      {d.status === "REJECTED" && <Callout tone="warning">{`Rejected: ${d.rejectReason ?? ""}`}</Callout>}
      {d.status === "APPROVED" && d.partyId && (
        <Callout tone="success">
          The customer was added. <Link href={customerHref(d.partyId)} className="underline" data-testid="registration-customer-link">Open the customer</Link>
        </Callout>
      )}
      {(d.status === "SENT" || d.status === "EXPIRED") && <p className="text-[13px] text-ink-3">{m.hint}</p>}
      {s && (
        <div className="flex flex-col gap-3" data-testid="registration-submitted">
          <dl className="grid grid-cols-2 gap-x-4 gap-y-1 text-[13px]">
            <dt className="text-ink-3">Name</dt><dd className="text-ink">{s.name}</dd>
            <dt className="text-ink-3">Type</dt><dd className="text-ink">{s.kind}</dd>
            <dt className="text-ink-3">GST registration</dt><dd className="text-ink">{s.registrationType}</dd>
            <dt className="text-ink-3">GSTIN</dt><dd className="font-mono text-ink">{s.gstin ?? "None"}</dd>
          </dl>
          <section aria-label="Contacts"><h3 className="text-[13px] font-medium text-ink">Contacts</h3>
            <ul className="mt-1 text-[13px] text-ink-2">{(s.contacts ?? []).map((c, i) => <li key={i}>{[c.person, c.designation, c.mobile, c.email].filter(Boolean).join(" · ")}</li>)}</ul></section>
          <section aria-label="Addresses"><h3 className="text-[13px] font-medium text-ink">Addresses</h3>
            <ul className="mt-1 text-[13px] text-ink-2">{(s.addresses ?? []).map((a, i) => <li key={i}>{[a.line1, a.line2, a.city, a.pincode].filter(Boolean).join(", ")}</li>)}</ul></section>
          <section aria-label="Licences"><h3 className="text-[13px] font-medium text-ink">Licences</h3>
            {(s.licences ?? []).length === 0 ? <p className="mt-1 text-[13px] text-ink-3">None given.</p> : <ul className="mt-1 text-[13px] text-ink-2">{(s.licences ?? []).map((l, i) => <li key={i} className="font-mono">{`${l.kind}${l.form ? ` ${l.form}` : ""} ${l.number}, valid to ${l.validTo}`}</li>)}</ul>}</section>
        </div>
      )}
      {canManage && (
        <div className="flex flex-wrap justify-end gap-2">
          {d.status === "PENDING" && (
            <>
              <Button variant="outline" onClick={() => { setReason(""); setReasonError(undefined); setRejecting(true); }} data-testid="registration-reject">Reject</Button>
              <Button onClick={doApprove} loading={approve.isPending} disabled={!canApprove} title={canApprove ? undefined : "You need permission to add customers."} data-testid="registration-approve">Approve and add</Button>
            </>
          )}
          {(d.status === "SENT" || d.status === "PENDING") && <Button variant="ghost" onClick={() => setRevoking(true)} data-testid="registration-revoke">Switch off the link</Button>}
        </div>
      )}
      <ConfirmDialog
        open={rejecting}
        onOpenChange={setRejecting}
        title="Reject this registration?"
        description={<span className="flex flex-col gap-2"><span>Nothing is added. Give the reason for your records.</span><Field label="Reason" error={reasonError}><Textarea rows={2} value={reason} onChange={(e) => setReason(e.target.value)} data-testid="registration-reason" /></Field></span>}
        confirmLabel="Reject"
        pending={reject.isPending}
        onConfirm={doReject}
      />
      <ConfirmDialog
        open={revoking}
        onOpenChange={setRevoking}
        title="Switch off this link?"
        description="The party can't use it any more. Anything already submitted stays for you to reject."
        confirmLabel="Switch off"
        tone="destructive"
        pending={revoke.isPending}
        onConfirm={() => revoke.mutate({ id, version }, { onSuccess: () => { toast.success("Link switched off."); setRevoking(false); }, onError: (e) => { setError(problemMessage(e, "Couldn’t switch off the link.")); setRevoking(false); } })}
      />
    </div>
  );
}
