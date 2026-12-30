"use client";

import { useState } from "react";
import type { BannedDrug } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataList, Pagination, ReportPage, SearchInput, Segmented, Tabs, TabsList, TabsTrigger, formatDate, type DataColumn } from "@marunthagam/ui";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { BANNED_MIN_SEARCH, BANNED_PAGE_SIZE, bannedSearchTerm, isLifted, tabCounts, targetText, type BannedTab } from "../bannedDrugs";
import { useBannedDrugOptions, useBannedDrugs } from "../queries";
import { BannedDrugDetails } from "./BannedDrugDetails";
import { BannedMatchesPanel } from "./BannedMatchesPanel";
import { BannedDrugForm } from "./BannedDrugForm";

const VIEW = "compliance.banned.view";
const MANAGE = "compliance.banned.manage";
const ALL_KINDS = "ALL";

/**
 * Banned & recalled drugs (/compliance/banned-drugs, CAT-12, CMP-06): the list the pharmacy keeps from official CDSCO and
 * gazette notices, with Active / Lifted / All tabs, a kind filter and search over the name, notice number, batch and
 * medicine. Add an entry; open one to see it and lift it. The official list staff load is only compared
 * with the medicines (BannedMatchesPanel); an active entry blocks sale and purchase. Needs compliance.banned.view;
 * recording and lifting need compliance.banned.manage. Keyboard: "/" focuses search, rows are buttons, Esc closes.
 */
export function BannedDrugsScreen() {
  const permissions = usePermissions();
  const allowed = permissions.has(VIEW);
  const canManage = permissions.has(MANAGE);
  const denied = !permissions.isPending && !permissions.isError && !allowed;
  const [search, setSearch] = useState("");
  const q = bannedSearchTerm(useDebouncedValue(search));
  const [tab, setTab] = useState<BannedTab>("ACTIVE");
  const [kind, setKind] = useState(ALL_KINDS);
  const [page, setPage] = useState(0);
  const [adding, setAdding] = useState(false);
  // The entry as it was opened (its version guards the lift); after a lift the drawer shows the answer.
  const [selected, setSelected] = useState<BannedDrug | null>(null);
  const options = useBannedDrugOptions(allowed);
  const entries = useBannedDrugs({ q, kind: kind === ALL_KINDS ? undefined : kind, status: tab }, page, allowed);
  const counts = tabCounts(entries.data?.summary);
  const kinds = [{ value: ALL_KINDS, label: "All kinds" }, ...(options.data?.kinds ?? []).map((k) => ({ value: k.code ?? "", label: k.label ?? "" }))];

  const header = {
    eyebrow: "Compliance",
    title: "Banned & recalled drugs",
    description: "Drugs your pharmacy must not sell or buy, recorded from official notices.",
  };

  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see the banned and recalled drug list. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }

  const tooShort = search.trim().length > 0 && search.trim().length < BANNED_MIN_SEARCH;
  const filtered = Boolean(q) || kind !== ALL_KINDS;
  const emptyTitle = filtered ? "No entries match." : tab === "LIFTED" ? "No lifted entries." : "No banned or recalled drugs recorded.";

  const filters = (
    <div className="flex flex-col gap-3">
      <Tabs
        value={tab}
        onValueChange={(v) => {
          setTab(v as BannedTab);
          setPage(0);
        }}
      >
        <TabsList aria-label="Status" data-testid="banned-tabs">
          <TabsTrigger value="ACTIVE" data-testid="banned-tab-active">
            Active ({counts.ACTIVE})
          </TabsTrigger>
          <TabsTrigger value="LIFTED" data-testid="banned-tab-lifted">
            Lifted ({counts.LIFTED})
          </TabsTrigger>
          <TabsTrigger value="ALL" data-testid="banned-tab-all">
            All ({counts.ALL})
          </TabsTrigger>
        </TabsList>
      </Tabs>
      <div className="flex flex-col gap-2 sm:flex-row sm:items-center">
        <SearchInput
          value={search}
          onChange={(v) => {
            setSearch(v);
            setPage(0);
          }}
          placeholder="Name, notice number, batch or medicine"
          label="Search banned and recalled drugs"
          data-testid="banned-search"
        />
        <Segmented
          aria-label="Kind"
          value={kind}
          onValueChange={(v) => {
            setKind(v);
            setPage(0);
          }}
          options={kinds}
        />
      </div>
      {tooShort && <p className="text-[12.5px] text-ink-3">Type at least {options.data?.limits?.minSearchLength ?? BANNED_MIN_SEARCH} characters to search.</p>}
    </div>
  );

  return (
    <>
      <ReportPage
        {...header}
        actions={
          canManage ? (
            <Button onClick={() => setAdding(true)} disabled={!options.data} data-testid="banned-add">
              Add entry
            </Button>
          ) : undefined
        }
        filters={filters}
        footer={<Pagination page={page} size={BANNED_PAGE_SIZE} totalItems={entries.data?.totalItems ?? 0} totalPages={entries.data?.totalPages ?? 0} onPageChange={setPage} busy={entries.isFetching} noun="entries" />}
      >
        <div className="flex flex-col gap-2" data-testid="banned-notices">
          <Callout tone="info">Your pharmacy decides what is on this list, from official CDSCO and gazette notices. Marunthagam never blocks a medicine for you.</Callout>
          <Callout tone="warning">While an entry is active, its medicine (or batch) can&rsquo;t be billed, dispatched, ordered or taken into stock. Link every entry to a medicine: an entry without one can&rsquo;t be checked.</Callout>
        </div>
        <BannedMatchesPanel canManage={canManage} />
        {options.isError && <Callout tone="critical">{problemMessage(options.error, "Couldn't load the choices for the form.")}</Callout>}
        {entries.isError ? (
          <Callout
            tone="critical"
            action={
              <Button variant="outline" size="sm" onClick={() => void entries.refetch()}>
                Try again
              </Button>
            }
          >
            {problemMessage(entries.error, "Couldn't load the banned and recalled drugs.")}
          </Callout>
        ) : (
          <DataList
            items={entries.data?.items ?? []}
            getKey={(e) => e.id ?? ""}
            columns={COLUMNS}
            stacked={stacked}
            onSelect={setSelected}
            selectedKey={selected?.id}
            loading={entries.isPending}
            emptyTitle={emptyTitle}
            data-testid="banned-list"
          />
        )}
      </ReportPage>
      {adding && options.data && <BannedDrugForm options={options.data} onClose={() => setAdding(false)} />}
      {selected && <BannedDrugDetails key={selected.id} entry={selected} options={options.data} canManage={canManage} onClose={() => setSelected(null)} onChanged={setSelected} />}
    </>
  );
}

const kindBadge = (e: BannedDrug) => <Badge tint={e.kind === "RECALLED" ? "amber" : "red"}>{e.kind === "RECALLED" ? "Recalled" : "Banned"}</Badge>;
const statusBadge = (e: BannedDrug) => <Badge tint={isLifted(e) ? "slate" : "green"}>{isLifted(e) ? "Lifted" : "Active"}</Badge>;
const noticeText = (e: BannedDrug) => `${e.referenceNo ?? ""} · ${formatDate(e.notifiedOn)}`;

const COLUMNS: DataColumn<BannedDrug>[] = [
  {
    id: "title",
    header: "Entry",
    track: "minmax(0,2.2fr)",
    cell: (e) => (
      <span className="flex min-w-0 flex-col">
        <span className={isLifted(e) ? "truncate font-medium text-ink-3" : "truncate font-medium text-ink"}>{e.title}</span>
        <span className="truncate text-[12.5px] text-ink-3">{targetText(e)}</span>
      </span>
    ),
  },
  { id: "kind", header: "Kind", track: "minmax(0,0.8fr)", cell: kindBadge },
  { id: "notice", header: "Notice", track: "minmax(0,1.6fr)", cell: (e) => <span className="truncate">{noticeText(e)}</span> },
  {
    id: "status",
    header: "Status",
    track: "minmax(0,1fr)",
    cell: (e) => (
      <span className="flex min-w-0 flex-wrap items-center gap-2">
        {statusBadge(e)}
        {isLifted(e) && <span className="text-[12.5px] text-ink-3">{formatDate(e.liftedOn)}</span>}
      </span>
    ),
  },
];

const stacked = (e: BannedDrug) => (
  <span className="flex min-w-0 flex-col gap-1">
    <span className="flex min-w-0 flex-wrap items-center gap-2">
      <span className={isLifted(e) ? "font-medium break-words text-ink-3" : "font-medium break-words text-ink"}>{e.title}</span>
      {kindBadge(e)}
      {statusBadge(e)}
    </span>
    <span className="text-[12.5px] break-words text-ink-3">{targetText(e)}</span>
    <span className="text-[12.5px] break-words text-ink-3">{noticeText(e)}</span>
  </span>
);
