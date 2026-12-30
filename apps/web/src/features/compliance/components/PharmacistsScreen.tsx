"use client";

import { useState } from "react";
import type { Pharmacist } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataList, Pagination, ReportPage, SearchInput, Select, Tabs, TabsList, TabsTrigger, formatDate, type DataColumn } from "@marunthagam/ui";
import { FormSheet } from "@/components/FormSheet";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { PHARMACIST_BANNER, PHARMACIST_MIN_SEARCH, PHARMACIST_NOT_BUILT, expiryMark, pharmacistRegistration, pharmacistSearchTerm, pharmacistTabCounts, pharmacistWorksAt, type PharmacistTab } from "../pharmacists";
import { PHARMACIST_PAGE_SIZE, usePharmacistOptions, usePharmacists } from "../queries";
import { PharmacistForm } from "./PharmacistForm";

const VIEW = "compliance.pharmacist.view";
const MANAGE = "compliance.pharmacist.manage";
const ALL_BRANCHES = "all";

/**
 * Pharmacist details (/compliance/pharmacists, CMP-04): the pharmacy's registered pharmacists, the list counter billing will
 * later choose the pharmacist on duty from. Active / Inactive tabs with counts, search by name or registration number, a
 * branch filter, add and edit in the drawer, deactivate and reactivate with a confirmation (never deleted). Expiry marks are
 * words only and never block anything. A pharmacist can be linked to the login they bill with.
 * Needs compliance.pharmacist.view; changing needs compliance.pharmacist.manage. Keyboard: "/" focuses search, rows are
 * buttons, Esc closes the drawer.
 */
export function PharmacistsScreen() {
  const permissions = usePermissions();
  const allowed = permissions.has(VIEW);
  const canManage = permissions.has(MANAGE);
  const denied = !permissions.isPending && !permissions.isError && !allowed;
  const [search, setSearch] = useState("");
  const options = usePharmacistOptions(allowed);
  const minSearch = options.data?.limits?.minSearchLength ?? PHARMACIST_MIN_SEARCH;
  const q = pharmacistSearchTerm(useDebouncedValue(search), minSearch);
  const [tab, setTab] = useState<PharmacistTab>("ACTIVE");
  const [branch, setBranch] = useState(ALL_BRANCHES);
  const [page, setPage] = useState(0);
  // "new" is the add form; a pharmacist is the edit form for the row as it was opened (its version guards the save).
  const [editing, setEditing] = useState<Pharmacist | "new" | null>(null);
  const pharmacists = usePharmacists({ q, status: tab, branchId: branch === ALL_BRANCHES ? undefined : branch }, page, allowed);
  const counts = pharmacistTabCounts(pharmacists.data?.summary);
  const warningDays = options.data?.limits?.expiryWarningDays;
  const branches = [{ value: ALL_BRANCHES, label: "All branches" }, ...(options.data?.branches ?? []).map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))];

  const header = {
    eyebrow: "Compliance",
    title: "Pharmacist details",
    description: "The registered pharmacists your pharmacy authorises.",
  };

  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see the pharmacist list. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }

  const tooShort = search.trim().length > 0 && search.trim().length < minSearch;
  const filtered = Boolean(q) || branch !== ALL_BRANCHES;
  const summary = pharmacists.data?.summary;
  const marked = (summary?.expired ?? 0) + (summary?.expiring ?? 0);

  const filters = (
    <div className="flex flex-col gap-3">
      <Tabs
        value={tab}
        onValueChange={(v) => {
          setTab(v as PharmacistTab);
          setPage(0);
        }}
      >
        <TabsList aria-label="Status" data-testid="pharmacist-tabs">
          <TabsTrigger value="ACTIVE" data-testid="pharmacist-tab-active">
            Active ({counts.ACTIVE})
          </TabsTrigger>
          <TabsTrigger value="INACTIVE" data-testid="pharmacist-tab-inactive">
            Inactive ({counts.INACTIVE})
          </TabsTrigger>
          <TabsTrigger value="ALL" data-testid="pharmacist-tab-all">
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
          placeholder="Name or registration number"
          label="Search pharmacists"
          data-testid="pharmacist-search"
        />
        <div className="sm:w-56">
          <Select
            aria-label="Branch"
            value={branch}
            onValueChange={(v) => {
              setBranch(v);
              setPage(0);
            }}
            options={branches}
          />
        </div>
      </div>
      {tooShort && <p className="text-[12.5px] text-ink-3">Type at least {minSearch} characters to search.</p>}
    </div>
  );

  const columns = pharmacistColumns(warningDays);
  const stacked = pharmacistStacked(warningDays);

  return (
    <>
      <ReportPage
        {...header}
        actions={
          canManage ? (
            <Button onClick={() => setEditing("new")} disabled={!options.data} data-testid="pharmacist-add">
              Add pharmacist
            </Button>
          ) : undefined
        }
        filters={filters}
        footer={<Pagination page={page} size={PHARMACIST_PAGE_SIZE} totalItems={pharmacists.data?.totalItems ?? 0} totalPages={pharmacists.data?.totalPages ?? 0} onPageChange={setPage} busy={pharmacists.isFetching} noun="pharmacists" />}
      >
        <div className="flex flex-col gap-2" data-testid="pharmacist-notices">
          <Callout tone="info">{PHARMACIST_BANNER}</Callout>
          <p className="text-[12.5px] text-ink-3">{PHARMACIST_NOT_BUILT}</p>
          {marked > 0 && (
            <Callout tone="warning">
              {summary?.expired ? `${summary.expired} active ${summary.expired === 1 ? "registration has" : "registrations have"} passed its valid-until date. ` : ""}
              {summary?.expiring ? `${summary.expiring} ${summary.expiring === 1 ? "ends" : "end"} within ${warningDays ?? 60} days. ` : ""}
              This is only a reminder; nothing is blocked.
            </Callout>
          )}
        </div>
        {options.isError && <Callout tone="critical">{problemMessage(options.error, "Couldn't load the choices for the form.")}</Callout>}
        {pharmacists.isError ? (
          <Callout
            tone="critical"
            action={
              <Button variant="outline" size="sm" onClick={() => void pharmacists.refetch()}>
                Try again
              </Button>
            }
          >
            {problemMessage(pharmacists.error, "Couldn't load the pharmacists.")}
          </Callout>
        ) : (
          <DataList
            items={pharmacists.data?.items ?? []}
            getKey={(p) => p.id ?? ""}
            columns={columns}
            stacked={stacked}
            onSelect={canManage && options.data ? (p) => setEditing(p) : undefined}
            loading={pharmacists.isPending}
            emptyTitle={filtered ? "No pharmacists match." : tab === "INACTIVE" ? "No inactive pharmacists." : "No pharmacists yet."}
            data-testid="pharmacist-list"
          />
        )}
      </ReportPage>
      <FormSheet open={editing !== null} title={editing === "new" ? "Add pharmacist" : "Edit pharmacist"} onClose={() => setEditing(null)}>
        {editing !== null && options.data && <PharmacistForm pharmacist={editing === "new" ? undefined : editing} options={options.data} onDone={() => setEditing(null)} />}
      </FormSheet>
    </>
  );
}

const name = (p: Pharmacist, warningDays: number | undefined) => {
  const mark = expiryMark(p, warningDays);
  return (
    <span className="flex min-w-0 flex-wrap items-center gap-2">
      <span className={p.status === "INACTIVE" ? "truncate font-medium text-ink-3" : "truncate font-medium text-ink"}>{p.name}</span>
      {p.status === "INACTIVE" && <Badge tint="slate">Inactive</Badge>}
      {mark && <Badge tint={mark.tint}>{mark.text}</Badge>}
    </span>
  );
};

const validUntilText = (p: Pharmacist) => (p.validUntil ? formatDate(p.validUntil) : "Not recorded");

const pharmacistColumns = (warningDays: number | undefined): DataColumn<Pharmacist>[] => [
  {
    id: "name",
    header: "Pharmacist",
    track: "minmax(0,2fr)",
    cell: (p) => (
      <span className="flex min-w-0 flex-col">
        {name(p, warningDays)}
        {(p.qualification || p.userName) && <span className="truncate text-[12.5px] text-ink-3">{[p.qualification, p.userName && `Signs in as ${p.userName}`].filter(Boolean).join(" · ")}</span>}
      </span>
    ),
  },
  { id: "registration", header: "Registration", track: "minmax(0,1.5fr)", cell: (p) => <span className="truncate">{pharmacistRegistration(p)}</span> },
  { id: "branch", header: "Works at", track: "minmax(0,1fr)", cell: (p) => <span className="truncate">{pharmacistWorksAt(p)}</span> },
  { id: "validUntil", header: "Valid until", track: "minmax(0,1fr)", cell: (p) => <span className="truncate">{validUntilText(p)}</span> },
  { id: "phone", header: "Mobile", track: "minmax(0,0.9fr)", cell: (p) => <span className="font-mono">{p.phone ?? "—"}</span> },
];

const pharmacistStacked = (warningDays: number | undefined) => (p: Pharmacist) => (
  <span className="flex min-w-0 flex-col gap-0.5">
    {name(p, warningDays)}
    {(p.qualification || p.userName) && <span className="text-[12.5px] text-ink-3">{[p.qualification, p.userName && `Signs in as ${p.userName}`].filter(Boolean).join(" · ")}</span>}
    <span className="text-[12.5px] text-ink-3">{[pharmacistRegistration(p), pharmacistWorksAt(p), p.validUntil ? `Valid until ${formatDate(p.validUntil)}` : null, p.phone].filter(Boolean).join(" · ")}</span>
  </span>
);
