"use client";

import { useEffect, useMemo, useState } from "react";
import type { AuditEntry } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataList, DatePicker, Field, FilterBar, PageHeader, Pagination, Select, cn, type DataColumn } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { AUDIT_PAGE_SIZE, useAuditEvents, useAuditOptions, type AuditFilter } from "../queries";
import { ANY, actionTint, dayRange, formatDateTime } from "../utils";
import { AuditEntryPanel } from "./AuditEntryPanel";

type Picked = { userId: string; module: string; entityType: string; action: string; fromDay: string; toDay: string };
type RecordFilter = { entityType: string; entityId: string; label: string };

const NO_FILTERS: Picked = { userId: ANY, module: ANY, entityType: ANY, action: ANY, fromDay: "", toDay: "" };

/**
 * /reports/audit (PLT-12): who changed what and when, newest first. Filters for period, person, kind of record and
 * action; an entry opens its before / after values, and "History of this record" narrows to one record. Read-only,
 * needs audit.log.view (the API checks every call). Keyboard: rows are buttons, Esc closes the open entry. Also the
 * Audit logs page (/admin/audit): the same screen as its Log tab (hideHeader: the page has its own), so both stay one rule.
 */
export function AuditScreen({ eyebrow = "Reports", title = "Audit report", hideHeader = false }: { eyebrow?: string; title?: string; hideHeader?: boolean } = {}) {
  const permissions = usePermissions();
  const canView = permissions.has("audit.log.view");
  const [picked, setPicked] = useState<Picked>(NO_FILTERS);
  const [record, setRecord] = useState<RecordFilter | null>(null);
  const [page, setPage] = useState(0);
  const [selectedId, setSelectedId] = useState<string | null>(null);

  const filter = useMemo<AuditFilter>(() => {
    const range = dayRange(picked.fromDay, picked.toDay);
    return {
      userId: picked.userId === ANY ? undefined : picked.userId,
      action: picked.action === ANY ? undefined : (picked.action as AuditFilter["action"]),
      module: picked.module === ANY ? undefined : (picked.module as AuditFilter["module"]),
      entityType: (record?.entityType ?? (picked.entityType === ANY ? undefined : picked.entityType)) as AuditFilter["entityType"],
      entityId: record?.entityId,
      ...range,
    };
  }, [picked, record]);

  const options = useAuditOptions();
  const events = useAuditEvents(filter, page);
  const list = events.data?.items ?? [];
  const selected = list.find((e) => e.id === selectedId) ?? null;
  const total = events.data?.totalItems ?? 0;
  const totalPages = events.data?.totalPages ?? 0;
  const filtered = record !== null || JSON.stringify(picked) !== JSON.stringify(NO_FILTERS);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") setSelectedId(null);
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, []);

  const pick = (patch: Partial<Picked>) => {
    setPicked((p) => ({ ...p, ...patch }));
    setPage(0);
    setSelectedId(null);
  };
  const showRecord = (entry: AuditEntry) => {
    setRecord({ entityType: entry.entityType ?? "", entityId: entry.entityId ?? "", label: entry.entityLabel ?? "Record" });
    setPage(0);
  };
  const clearAll = () => {
    setPicked(NO_FILTERS);
    setRecord(null);
    setPage(0);
    setSelectedId(null);
  };

  if (!permissions.isPending && !permissions.isError && !canView) {
    return (
      <div className="flex flex-col gap-4">
        {!hideHeader && <PageHeader eyebrow={eyebrow} title={title} className="mb-0" />}
        <Callout tone="warning">You don&rsquo;t have access to the audit log. Ask the business owner if you need it.</Callout>
      </div>
    );
  }

  const people = [{ value: ANY, label: "Everyone" }, ...(options.data?.people ?? []).map((p) => ({ value: p.id ?? "", label: p.name ?? "" }))];
  const modules = [{ value: ANY, label: "Every area" }, ...(options.data?.modules ?? []).map((o) => ({ value: o.code ?? "", label: o.label ?? "" }))];
  const kinds = [{ value: ANY, label: "Every kind" }, ...(options.data?.entityTypes ?? []).map((o) => ({ value: o.code ?? "", label: o.label ?? "" }))];
  const actions = [{ value: ANY, label: "Every action" }, ...(options.data?.actions ?? []).map((o) => ({ value: o.code ?? "", label: o.label ?? "" }))];

  return (
    <div className="flex flex-col gap-4">
      {!hideHeader && (
        <PageHeader
          eyebrow={eyebrow}
          title={title}
          description="Who changed what, and when: sign-ins, set-up, people, roles and permissions. Entries can't be edited or removed."
          className="mb-0"
        />
      )}

      <FilterBar onClear={clearAll} canClear={filtered} data-testid="audit-filters">
        <Field label="From">
          <DatePicker value={picked.fromDay} max={picked.toDay || undefined} onChange={(v) => pick({ fromDay: v })} placeholder="Any day" />
        </Field>
        <Field label="To">
          <DatePicker value={picked.toDay} min={picked.fromDay || undefined} onChange={(v) => pick({ toDay: v })} placeholder="Today" />
        </Field>
        <Field label="Person">
          <Select value={picked.userId} onValueChange={(v) => pick({ userId: v })} options={people} />
        </Field>
        <Field label="Area">
          <Select value={picked.module} onValueChange={(v) => pick({ module: v })} options={modules} />
        </Field>
        <Field label="Record">
          <Select value={record ? ANY : picked.entityType} disabled={record !== null} onValueChange={(v) => pick({ entityType: v })} options={kinds} />
        </Field>
        <Field label="Action">
          <Select value={picked.action} onValueChange={(v) => pick({ action: v })} options={actions} />
        </Field>
      </FilterBar>

      {record && (
        <div className="flex flex-wrap items-center gap-2 text-[13px] text-ink-2" data-testid="audit-record-filter">
          <Badge tint="violet">{record.label}</Badge>
          <span>History of one record only</span>
          <Button variant="outline" size="sm" onClick={() => setRecord(null)}>
            Show every record
          </Button>
        </div>
      )}

      {events.isError || options.isError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void Promise.all([events.refetch(), options.refetch()])}>
              Try again
            </Button>
          }
        >
          {problemMessage(events.error ?? options.error, "Couldn't load the audit report.")}
        </Callout>
      ) : (
        <div className={cn("grid items-start gap-4", selected && "lg:grid-cols-[minmax(0,1fr)_420px]")}>
          <div className="flex min-w-0 flex-col gap-3">
            <DataList
              items={list}
              getKey={(e) => e.id ?? ""}
              columns={COLUMNS}
              stacked={stacked}
              compact={selected !== null}
              onSelect={(e) => setSelectedId(e.id ?? null)}
              selectedKey={selectedId}
              loading={events.isPending}
              emptyTitle={filtered ? "Nothing matches these filters." : "Nothing recorded yet."}
              data-testid="audit-list"
            />
            <Pagination page={page} size={AUDIT_PAGE_SIZE} totalItems={total} totalPages={totalPages} onPageChange={setPage} busy={events.isFetching} previousLabel="Newer" nextLabel="Older" />
          </div>
          {selected && (
            <div className="order-first lg:order-none">
              <AuditEntryPanel key={selected.id} entry={selected} onClose={() => setSelectedId(null)} onShowRecord={record ? undefined : () => showRecord(selected)} />
            </div>
          )}
        </div>
      )}
    </div>
  );
}

/** Wide layout columns, and two lines per entry on phones or beside an open entry. */
const COLUMNS: DataColumn<AuditEntry>[] = [
  { id: "when", header: "When", track: "170px", cell: (e) => <span className="font-mono text-[12.5px] text-ink-3">{formatDateTime(e.at)}</span> },
  { id: "who", header: "Who", track: "minmax(0,1fr)", cell: (e) => <span className="block truncate text-[13px] text-ink-2">{e.userName ?? "System"}</span> },
  { id: "action", header: "Action", track: "120px", cell: (e) => <Badge tint={actionTint(e.action)}>{e.actionLabel}</Badge> },
  {
    id: "what",
    header: "What",
    track: "minmax(0,2.4fr)",
    cell: (e) => (
      <>
        <span className="block truncate text-[13.5px] text-ink">{e.summary}</span>
        <span className="block text-[12px] text-ink-4">{e.entityLabel}</span>
      </>
    ),
  },
];

function stacked(e: AuditEntry) {
  return (
    <>
      <span className="flex min-w-0 items-center gap-2">
        <span className="min-w-0 flex-1 truncate text-[13.5px] text-ink">{e.summary}</span>
        <Badge tint={actionTint(e.action)}>{e.actionLabel}</Badge>
      </span>
      <span className="truncate text-[12px] text-ink-3">
        <span className="font-mono">{formatDateTime(e.at)}</span> · {e.userName ?? "System"} · {e.entityLabel}
      </span>
    </>
  );
}
