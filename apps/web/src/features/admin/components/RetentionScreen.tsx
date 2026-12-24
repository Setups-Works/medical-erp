"use client";

import { useState } from "react";
import type { DeletionRequest, RetentionPolicy } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, Checkbox, Field, Input, PageHeader, SearchInput, Select, Skeleton, formatDate } from "@marunthagam/ui";
import { useCustomerChoices } from "../customerChoices";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useDecideDeletion, useOpenDeletion, useRetention, useSaveRetention } from "../retentionQueries";

/** /admin/retention (ADM-09, CMP-07): how long records are kept, and patients' deletion requests. */
export function RetentionScreen() {
  const permissions = usePermissions();
  const data = useRetention();
  const manage = permissions.has("compliance.retention.manage");

  if (!permissions.isPending && !permissions.has("compliance.retention.view")) return <Callout tone="critical">You don&rsquo;t have permission to see data retention.</Callout>;
  return (
    <div className="flex flex-col gap-4">
      <PageHeader title="Data retention" description="How long each kind of record is kept, and patients' requests to delete their data." />
      {data.isError && <Callout tone="critical">{problemMessage(data.error, "Couldn't load the retention settings.")}</Callout>}
      {data.isPending && <Skeleton className="h-40" />}
      {(data.data?.policies ?? []).map((p) => (
        <PolicyCard key={`${p.code}-${p.keepYears}-${p.legalHold}`} policy={p} manage={manage} />
      ))}
      {data.data && <Requests requests={data.data.requests ?? []} manage={manage} />}
    </div>
  );
}

function PolicyCard({ policy, manage }: { policy: RetentionPolicy; manage: boolean }) {
  const save = useSaveRetention();
  const [years, setYears] = useState(String(policy.keepYears));
  const [hold, setHold] = useState(!!policy.legalHold);
  const min = policy.minimumYears ?? 1;
  const n = Number(years);
  const valid = Number.isInteger(n) && n >= min && n <= 30;
  return (
    <Card className="flex flex-col gap-2 p-4" data-testid={`retention-${policy.code}`}>
      <h2 className="text-[14px] font-medium text-ink">{policy.label}</h2>
      <p className="text-[12.5px] text-ink-3">{policy.legalBasis}</p>
      <form
        className="flex flex-wrap items-end gap-3"
        noValidate
        onSubmit={(e) => {
          e.preventDefault();
          if (valid) save.mutate({ code: policy.code ?? "", keepYears: n, legalHold: hold });
        }}
      >
        <Field label="Keep for (years)" hint={`At least ${min}.`} error={valid ? undefined : `Enter ${min} to 30 years.`}>
          <Input inputMode="numeric" value={years} disabled={!manage} onChange={(e) => setYears(e.target.value)} />
        </Field>
        <label className="flex items-center gap-2 pb-2 text-[13px] text-ink">
          <Checkbox checked={hold} disabled={!manage} onChange={(e) => setHold(e.target.checked)} />
          Legal hold
        </label>
        {manage && (
          <Button type="submit" size="sm" loading={save.isPending} disabled={!valid} aria-label={`Save ${policy.label}`}>
            Save
          </Button>
        )}
      </form>
      {save.isError && <Callout tone="critical">{problemMessage(save.error, "Couldn't save the period.")}</Callout>}
      {save.isSuccess && <p className="text-[12.5px] text-ink-3">Saved.</p>}
    </Card>
  );
}

const STATUS: Record<string, string> = { OPEN: "Open", DONE: "Completed", REFUSED: "Refused" };

function Requests({ requests, manage }: { requests: DeletionRequest[]; manage: boolean }) {
  const open = useOpenDeletion();
  const decide = useDecideDeletion();
  const [search, setSearch] = useState("");
  const customers = useCustomerChoices(search);
  const [customerId, setCustomerId] = useState("");
  const [note, setNote] = useState("");
  const [reason, setReason] = useState("");
  return (
    <Card className="flex flex-col gap-3 p-4" data-testid="deletion-requests">
      <h2 className="text-[14px] font-medium text-ink">Deletion requests</h2>
      <p className="text-[12.5px] text-ink-3">Completing a request removes the health profile and consent. Bills and registers stay for the periods above.</p>
      {manage && (
        <form
          className="flex flex-col gap-2 sm:flex-row sm:items-end"
          noValidate
          onSubmit={(e) => {
            e.preventDefault();
            if (customerId) open.mutate({ customerId, note: note || undefined }, { onSuccess: () => setNote("") });
          }}
        >
          <SearchInput label="Find a customer" placeholder="Find a customer" value={search} onChange={setSearch} slashToFocus={false} />
          <Field label="Customer">
            <Select value={customerId} onValueChange={setCustomerId} options={customers} placeholder="Choose a customer" />
          </Field>
          <Field label="Note (optional)">
            <Input maxLength={500} value={note} onChange={(e) => setNote(e.target.value)} />
          </Field>
          <Button type="submit" size="sm" loading={open.isPending} disabled={!customerId}>
            Record request
          </Button>
        </form>
      )}
      {open.isError && <Callout tone="critical">{problemMessage(open.error, "Couldn't record the request.")}</Callout>}
      {decide.isError && <Callout tone="critical">{problemMessage(decide.error, "Couldn't update the request.")}</Callout>}
      {requests.length === 0 && <p className="text-[12.5px] text-ink-3">No requests.</p>}
      <ul className="flex flex-col divide-y divide-line">
        {requests.map((r) => (
          <li key={r.id} className="flex flex-col gap-2 py-2" data-testid="deletion-row">
            <div className="flex flex-wrap items-center gap-2">
              <span className="min-w-0 flex-1 text-[13.5px] text-ink">{`${r.customerName} · ${formatDate(r.requestedOn ?? "")}`}</span>
              <Badge>{STATUS[r.status ?? ""] ?? r.status}</Badge>
            </div>
            {(r.note || r.decisionNote) && <p className="text-[12.5px] text-ink-3">{[r.note, r.decisionNote].filter(Boolean).join(" · ")}</p>}
            {manage && r.status === "OPEN" && (
              <div className="flex flex-col gap-2 sm:flex-row sm:items-end">
                <Field label="Reason, if refusing">
                  <Input maxLength={500} value={reason} onChange={(e) => setReason(e.target.value)} />
                </Field>
                <Button size="sm" variant="destructive" loading={decide.isPending} onClick={() => decide.mutate({ id: r.id ?? "", done: true })}>
                  Delete health data
                </Button>
                <Button size="sm" variant="outline" disabled={!reason.trim()} onClick={() => decide.mutate({ id: r.id ?? "", done: false, note: reason })}>
                  Refuse
                </Button>
              </div>
            )}
          </li>
        ))}
      </ul>
    </Card>
  );
}
