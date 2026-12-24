"use client";

import { useEffect, useState } from "react";
import type { SoldLicense } from "@marunthagam/api-client";
import { Badge, Button, Callout, DatePicker, EmptyState, Field, FilterBar, Input, PageHeader, Pagination, Select, Skeleton, formatDate } from "@marunthagam/ui";
import { FormSheet } from "@/components/FormSheet";
import { problemMessage } from "@/lib/problem";
import { useLicenses, type LicenseStatus } from "../licenseQueries";
import { usePlatformStaff } from "../session";
import { BillingProfileForm } from "./BillingProfileForm";
import { LicenseDetail } from "./LicenseDetail";
import { LicenseIssueForm } from "./LicenseIssueForm";

const ALL = "ALL";
const STATUSES = [
  { value: ALL, label: "Any status" },
  { value: "ISSUED", label: "Not activated" },
  { value: "ACTIVE", label: "Active" },
  { value: "SCHEDULED", label: "Waiting to start" },
  { value: "SUSPENDED", label: "Suspended" },
  { value: "REVOKED", label: "Revoked" },
];
const statusLabel = (s: string | undefined) => STATUSES.find((x) => x.value === s)?.label ?? s ?? "";

/** /platform/licenses (LIC-02, LIC-08): issue license keys and manage them. Marunthagam staff only; the API checks every call. */
export function LicensesScreen() {
  const staff = usePlatformStaff();
  const canView = staff?.permissions?.includes("platform.license.view") ?? false;
  const canManage = staff?.permissions?.includes("platform.license.manage") ?? false;
  const [status, setStatus] = useState(ALL);
  const [planId, setPlanId] = useState(ALL);
  const [expiring, setExpiring] = useState("");
  const [q, setQ] = useState("");
  const [page, setPage] = useState(0);
  const [open, setOpen] = useState<SoldLicense | "new" | null>(null);
  const [billing, setBilling] = useState(false);
  const canBill = staff?.permissions?.includes("platform.billing.manage") ?? false;
  useEffect(() => setPage(0), [status, planId, expiring, q]);
  const filter = { status: status === ALL ? undefined : (status as LicenseStatus), planId: planId === ALL ? undefined : planId, expiringBefore: expiring || undefined, q: q.trim() || undefined };
  const licenses = useLicenses(filter, page, canView);
  const plans = licenses.data?.planOptions ?? [];
  const list = licenses.data?.items ?? [];
  const header = (
    <PageHeader
      eyebrow="Platform"
      title="License console"
      description="License keys sold: issue, extend, suspend, revoke and transfer."
      className="mb-0"
      actions={
        <>
          {canBill && <Button variant="outline" onClick={() => setBilling(true)} data-testid="billing-open">Billing details</Button>}
          {canManage && <Button onClick={() => setOpen("new")} data-testid="license-add">Issue license</Button>}
        </>
      }
    />
  );

  if (!canView) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to see licenses.</Callout>
      </div>
    );
  }

  return (
    <div className="flex flex-col gap-4" data-testid="licenses">
      {header}
      <FilterBar onClear={() => { setStatus(ALL); setPlanId(ALL); setExpiring(""); setQ(""); }} canClear={Boolean(q || expiring || status !== ALL || planId !== ALL)}>
        <Field label="Search">
          <Input value={q} maxLength={100} placeholder="Buyer, business or key end" onChange={(e) => setQ(e.target.value)} />
        </Field>
        <Field label="Status">
          <Select value={status} onValueChange={setStatus} options={STATUSES} />
        </Field>
        <Field label="Plan">
          <Select value={planId} onValueChange={setPlanId} options={[{ value: ALL, label: "Any plan" }, ...plans.map((p) => ({ value: p.id ?? "", label: p.name ?? "" }))]} />
        </Field>
        <Field label="Expiring before">
          <DatePicker value={expiring} onChange={setExpiring} placeholder="Any date" />
        </Field>
      </FilterBar>
      <FormSheet open={billing} title="Billing details" onClose={() => setBilling(false)}>
        {billing && <BillingProfileForm onDone={() => setBilling(false)} />}
      </FormSheet>
      <FormSheet open={open !== null} title={open === "new" ? "Issue license" : (open?.buyerName ?? "License")} onClose={() => setOpen(null)}>
        {open === "new" && <LicenseIssueForm plans={plans} onDone={() => setOpen(null)} />}
        {open !== null && open !== "new" && <LicenseDetail id={open.id ?? ""} plans={plans} canManage={canManage} />}
      </FormSheet>
      {licenses.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void licenses.refetch()}>Try again</Button>}>
          {problemMessage(licenses.error, "Couldn't load the licenses.")}
        </Callout>
      ) : licenses.isPending ? (
        <Skeleton className="h-40" />
      ) : list.length === 0 ? (
        <EmptyState title="No licenses match." />
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]">
          {list.map((l) => (
            <li key={l.id} className="flex flex-wrap items-center gap-x-4 gap-y-2 px-4 py-3" data-testid="license-row">
              <span className="min-w-0 flex-1 basis-52">
                <span className="block break-words font-medium text-ink">
                  {l.buyerName} <span className="font-mono text-[12px] text-ink-3">…{l.keyLast4}</span>
                </span>
                <span className="block text-[12.5px] text-ink-3">{`${l.planName}${l.trial ? " (trial)" : ""} · ${formatDate(l.startsAt ?? "")} to ${formatDate(l.expiresAt ?? "")}${l.tenantName ? ` · ${l.tenantName}` : ""}`}</span>
              </span>
              <Badge tint={l.status === "ACTIVE" ? undefined : "amber"}>{statusLabel(l.status)}</Badge>
              <Button variant="outline" size="sm" onClick={() => setOpen(l)} aria-label={`Open ${l.buyerName}`}>
                Open
              </Button>
            </li>
          ))}
        </ul>
      )}
      <Pagination page={page} size={25} totalItems={licenses.data?.totalItems ?? 0} totalPages={licenses.data?.totalPages ?? 0} onPageChange={setPage} busy={licenses.isFetching} noun="licenses" />
    </div>
  );
}
