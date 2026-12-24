"use client";

import { useEffect, useState } from "react";
import { toast } from "sonner";
import type { FraudAlert } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataList, Field, Pagination, Segmented, Select, formatDate, type DataColumn } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { FRAUD_PAGE_SIZE, useFraudAlerts, useFraudRules, useRunFraudCheck } from "../queries";
import { STATUS_LABEL, STATUS_TINT } from "../utils";
import { CaseSheet } from "./CaseSheet";

const ALL = "ALL";

/** The alerts, newest first, filtered by status and rule. Click one to work it as a case; "Check now" checks today against the rules. */
export function AlertsPanel() {
  const permissions = usePermissions();
  const canManage = permissions.has("reporting.fraud.manage");
  const [status, setStatus] = useState(ALL);
  const [rule, setRule] = useState(ALL);
  const [page, setPage] = useState(0);
  const [open, setOpen] = useState<string | null>(null);
  const rules = useFraudRules();
  const list = useFraudAlerts({ status: status === ALL ? undefined : status, rule: rule === ALL ? undefined : rule }, page);
  const run = useRunFraudCheck();
  useEffect(() => setPage(0), [status, rule]);
  const d = list.data;
  const columns: DataColumn<FraudAlert>[] = [
    { id: "what", header: "Alert", track: "minmax(0,1.6fr)", cell: (a) => <><span className="block truncate font-medium text-ink">{a.ruleLabel} · {a.userName}</span><span className="block truncate text-[12.5px] text-ink-3">{a.detail}</span></> },
    { id: "day", header: "Day", track: "110px", className: "text-ink-2", cell: (a) => formatDate(a.day ?? "") },
    { id: "notes", header: "Notes", track: "70px", className: "text-ink-2", cell: (a) => a.notes },
    { id: "status", header: "Status", track: "130px", cell: (a) => <Badge tint={STATUS_TINT[a.status ?? "OPEN"]}>{STATUS_LABEL[a.status ?? "OPEN"]}</Badge> },
  ];
  return (
    <div className="flex flex-col gap-3" data-testid="fraud-alerts">
      <div className="flex flex-wrap items-end gap-3">
        <Segmented aria-label="Status" value={status} onValueChange={setStatus} options={[{ value: ALL, label: "All" }, { value: "OPEN", label: "Open" }, { value: "REVIEWING", label: "Reviewing" }, { value: "CONFIRMED", label: "Confirmed" }, { value: "DISMISSED", label: "Dismissed" }]} />
        <div className="min-w-48"><Field label="Rule"><Select value={rule} onValueChange={setRule} options={[{ value: ALL, label: "Every rule" }, ...(rules.data ?? []).map((r) => ({ value: r.code ?? "", label: r.label ?? "" }))]} data-testid="fraud-rule-filter" /></Field></div>
        {canManage && <Button variant="outline" loading={run.isPending} onClick={() => run.mutate(undefined, { onSuccess: (r) => toast.success(r.raised ? `${r.raised} new ${r.raised === 1 ? "alert" : "alerts"}.` : "Nothing new to flag today."), onError: (e) => toast.error(problemMessage(e, "Couldn’t run the check.")) })} data-testid="fraud-run">Check now</Button>}
      </div>
      {(d?.openCount ?? 0) > 0 && <p className="text-[12.5px] text-ink-3" data-testid="fraud-open-count">{d?.openCount} still being worked.</p>}
      {list.isError ? <Callout tone="critical">{problemMessage(list.error, "Couldn’t load the alerts.")}</Callout> : (
        <DataList items={d?.items ?? []} getKey={(a) => a.id ?? ""} columns={columns} onSelect={(a) => setOpen(a.id ?? null)}
          stacked={(a) => (<><span className="flex items-center gap-2"><span className="font-medium">{a.ruleLabel}</span><Badge tint={STATUS_TINT[a.status ?? "OPEN"]}>{STATUS_LABEL[a.status ?? "OPEN"]}</Badge></span><span className="text-[12.5px] text-ink-3">{a.userName} · {a.detail}</span></>)}
          loading={list.isPending} emptyTitle="No fraud alert." data-testid="fraud-list" />
      )}
      <Pagination page={page} size={FRAUD_PAGE_SIZE} totalItems={d?.totalItems ?? 0} totalPages={d?.totalPages ?? 0} onPageChange={setPage} busy={list.isFetching} noun="alerts" />
      {open && <CaseSheet id={open} onClose={() => setOpen(null)} />}
    </div>
  );
}
