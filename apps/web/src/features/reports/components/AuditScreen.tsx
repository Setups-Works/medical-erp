"use client";

import { useEffect, useMemo, useState } from "react";
import type { AuditEntry } from "@meno/api-client";
import { Badge, Button, Callout, DatePicker, EmptyState, Field, Icon, PageHeader, Select, Skeleton, cn } from "@meno/ui";
import { useMediaQuery } from "@/hooks/useMediaQuery";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { AUDIT_PAGE_SIZE, useAuditEvents, useAuditOptions, type AuditFilter } from "../queries";
import { ANY, actionTint, dayRange, formatDateTime, rangeLabel } from "../utils";
import { AuditEntryPanel } from "./AuditEntryPanel";

type Picked = { userId: string; entityType: string; action: string; fromDay: string; toDay: string };
type RecordFilter = { entityType: string; entityId: string; label: string };

const NO_FILTERS: Picked = { userId: ANY, entityType: ANY, action: ANY, fromDay: "", toDay: "" };

/**
 * /reports/audit (PLT-12): who changed what and when, newest first. Filters for period, person, kind of record and
 * action; an entry opens its before / after values, and "History of this record" narrows to one record. Read-only,
 * needs audit.log.view (the API checks every call). Keyboard: rows are buttons, Esc closes the open entry.
 */
export function AuditScreen() {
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
        <PageHeader eyebrow="Reports" title="Audit report" className="mb-0" />
        <Callout tone="warning">You don&rsquo;t have access to the audit report. Ask the business owner if you need it.</Callout>
      </div>
    );
  }

  const people = [{ value: ANY, label: "Everyone" }, ...(options.data?.people ?? []).map((p) => ({ value: p.id ?? "", label: p.name ?? "" }))];
  const kinds = [{ value: ANY, label: "Every kind" }, ...(options.data?.entityTypes ?? []).map((o) => ({ value: o.code ?? "", label: o.label ?? "" }))];
  const actions = [{ value: ANY, label: "Every action" }, ...(options.data?.actions ?? []).map((o) => ({ value: o.code ?? "", label: o.label ?? "" }))];

  return (
    <div className="flex flex-col gap-4">
      <PageHeader
        eyebrow="Reports"
        title="Audit report"
        description="Who changed what, and when: sign-ins, set-up, people, roles and permissions. Entries can't be edited or removed."
        className="mb-0"
      />

      <div className="grid grid-cols-2 gap-3 md:grid-cols-3 xl:grid-cols-[repeat(5,minmax(0,1fr))_auto] xl:items-end" data-testid="audit-filters">
        <Field label="From">
          <DatePicker value={picked.fromDay} max={picked.toDay || undefined} onChange={(v) => pick({ fromDay: v })} placeholder="Any day" />
        </Field>
        <Field label="To">
          <DatePicker value={picked.toDay} min={picked.fromDay || undefined} onChange={(v) => pick({ toDay: v })} placeholder="Today" />
        </Field>
        <Field label="Person">
          <Select value={picked.userId} onValueChange={(v) => pick({ userId: v })} options={people} />
        </Field>
        <Field label="Record">
          <Select value={record ? ANY : picked.entityType} disabled={record !== null} onValueChange={(v) => pick({ entityType: v })} options={kinds} />
        </Field>
        <Field label="Action">
          <Select value={picked.action} onValueChange={(v) => pick({ action: v })} options={actions} />
        </Field>
        <Button variant="ghost" onClick={clearAll} disabled={!filtered} className="self-end">
          <Icon name="x" />
          Clear filters
        </Button>
      </div>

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
            <EntryList entries={list} loading={events.isPending} selectedId={selectedId} onSelect={setSelectedId} filtered={filtered} compact={selected !== null} />
            {total > 0 && (
              <div className="flex flex-wrap items-center justify-between gap-2 text-[12.5px] text-ink-3">
                <span aria-live="polite">{rangeLabel(page, AUDIT_PAGE_SIZE, total)}</span>
                <div className="flex gap-2">
                  <Button variant="outline" size="sm" disabled={page === 0 || events.isFetching} onClick={() => setPage((p) => p - 1)}>
                    <Icon name="arrow-left" />
                    Newer
                  </Button>
                  <Button variant="outline" size="sm" disabled={page + 1 >= totalPages || events.isFetching} onClick={() => setPage((p) => p + 1)}>
                    Older
                    <Icon name="arrow-right" />
                  </Button>
                </div>
              </div>
            )}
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

const COLUMNS = "grid-cols-[170px_minmax(0,1fr)_120px_minmax(0,2.4fr)]";

/**
 * Wide screens show columns; phones, and the list beside an open entry, show two lines per entry (what happened,
 * then when / who / kind) so nothing is cut to a few letters.
 */
function EntryList({ entries, loading, selectedId, onSelect, filtered, compact }: { entries: AuditEntry[]; loading: boolean; selectedId: string | null; onSelect: (id: string) => void; filtered: boolean; compact: boolean }) {
  const wide = useMediaQuery("(min-width: 768px)") && !compact;
  if (loading) {
    return (
      <div className="flex flex-col gap-2" aria-busy="true" aria-label="Loading">
        {[0, 1, 2, 3].map((i) => (
          <Skeleton key={i} className="h-12" />
        ))}
      </div>
    );
  }
  if (entries.length === 0) {
    return <EmptyState className="rounded-tile shadow-[inset_0_0_0_1px_var(--line)]" title={filtered ? "Nothing matches these filters." : "Nothing recorded yet."} />;
  }
  return (
    <div className="overflow-hidden rounded-tile shadow-[inset_0_0_0_1px_var(--line)]">
      {wide && (
        <div className={cn("grid gap-3 border-b border-line bg-side px-4 py-2 text-[12.5px] font-medium text-ink-3", COLUMNS)} aria-hidden="true">
          <span>When</span>
          <span>Who</span>
          <span>Action</span>
          <span>What</span>
        </div>
      )}
      <ul className="flex flex-col divide-y divide-line" data-testid="audit-list">
        {entries.map((e) => (
          <li key={e.id}>
            <button
              type="button"
              onClick={() => onSelect(e.id ?? "")}
              aria-current={selectedId === e.id ? "true" : undefined}
              className={cn("w-full px-4 py-2.5 text-left hover:bg-hover", wide ? cn("grid min-h-10 items-center gap-3", COLUMNS) : "flex flex-col gap-1", selectedId === e.id && "bg-accent-wash")}
            >
              {wide ? (
                <>
                  <span className="font-mono text-[12.5px] text-ink-3">{formatDateTime(e.at)}</span>
                  <span className="truncate text-[13px] text-ink-2">{e.userName ?? "System"}</span>
                  <span>
                    <Badge tint={actionTint(e.action)}>{e.actionLabel}</Badge>
                  </span>
                  <span className="min-w-0">
                    <span className="block truncate text-[13.5px] text-ink">{e.summary}</span>
                    <span className="block text-[12px] text-ink-4">{e.entityLabel}</span>
                  </span>
                </>
              ) : (
                <>
                  <span className="flex min-w-0 items-center gap-2">
                    <span className="min-w-0 flex-1 truncate text-[13.5px] text-ink">{e.summary}</span>
                    <Badge tint={actionTint(e.action)}>{e.actionLabel}</Badge>
                  </span>
                  <span className="truncate text-[12px] text-ink-3">
                    <span className="font-mono">{formatDateTime(e.at)}</span> · {e.userName ?? "System"} · {e.entityLabel}
                  </span>
                </>
              )}
            </button>
          </li>
        ))}
      </ul>
    </div>
  );
}
