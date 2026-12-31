"use client";

import { useState } from "react";
import type { Rack } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataList, Pagination, ReportPage, SearchInput, Segmented, Select, type DataColumn } from "@marunthagam/ui";
import { FormSheet } from "@/components/FormSheet";
import { searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { RACK_PAGE_SIZE, useRackBranches, useRacks } from "../queries";
import { RACK_MANAGE, RACK_VIEW, branchChoices, isSearchTooShort } from "../utils";
import { RackForm } from "./RackForm";
import { RackItems } from "./RackItems";

type Status = "ACTIVE" | "INACTIVE" | "ALL";
const STATUS_OPTIONS = [
  { value: "ACTIVE", label: "Active" },
  { value: "INACTIVE", label: "Inactive" },
  { value: "ALL", label: "All" },
] as const;
const ALL_BRANCHES = "ALL";

/**
 * Rack management (/inventory/racks, CAT-07): the shelf, rack and bin places of each branch (search by code or name,
 * branch and status filters, server paging). Add and edit in a drawer; a rack is made inactive, never deleted, and never
 * moves branch. "Medicines" opens what is kept on a rack. With catalog.rack.manage the buttons show; with only catalog.rack.view
 * it is read-only. "/" focuses search, Esc clears it or closes the drawer.
 */
export function RacksScreen() {
  const permissions = usePermissions();
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [status, setStatus] = useState<Status>("ACTIVE");
  const [branchId, setBranchId] = useState(ALL_BRANCHES);
  const [page, setPage] = useState(0);
  const [adding, setAdding] = useState(false);
  const [editingId, setEditingId] = useState<string | null>(null);
  const [open, setOpen] = useState<Rack | null>(null);
  const racks = useRacks({ q, active: status === "ALL" ? undefined : status === "ACTIVE", branchId: branchId === ALL_BRANCHES ? undefined : branchId }, page);
  const team = useRackBranches();
  const canManage = permissions.has(RACK_MANAGE);
  const denied = !permissions.isPending && !permissions.isError && !permissions.has(RACK_VIEW);

  const header = {
    eyebrow: "Inventory",
    title: "Rack management",
    description: "The shelf, rack and bin places in each branch, and the medicines kept on them.",
    actions: !denied && canManage ? <Button onClick={() => setAdding(true)} data-testid="add-rack">Add rack</Button> : undefined,
  };
  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see racks. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }

  const list = racks.data?.items ?? [];
  const branches = branchChoices(team.data?.branches, list);
  const filtered = Boolean(q) || status !== "ACTIVE" || branchId !== ALL_BRANCHES;
  const branchesNote = team.isError ? "The full branch list isn’t available to you, so only branches that already have racks are offered." : undefined;
  const editing = list.find((r) => r.id === editingId);
  const reset = <T,>(set: (v: T) => void) => (v: T) => {
    set(v);
    setPage(0);
  };

  const filters = (
    <div className="flex flex-col gap-2">
      <div className="flex flex-col gap-2 sm:flex-row sm:flex-wrap sm:items-center" data-testid="rack-filters">
        <SearchInput value={search} onChange={reset(setSearch)} placeholder="Search code or name" label="Search racks" data-testid="rack-search" />
        {branches.length > 1 && (
          <Select
            value={branchId}
            onValueChange={reset(setBranchId)}
            options={[{ value: ALL_BRANCHES, label: "All branches" }, ...branches.map((b) => ({ value: b.id, label: b.name }))]}
            className="sm:w-52"
            aria-label="Branch"
          />
        )}
        <Segmented aria-label="Status" value={status} onValueChange={(v) => reset(setStatus)(v as Status)} options={STATUS_OPTIONS} />
      </div>
      {isSearchTooShort(search) && <p className="text-[12.5px] text-ink-3">Type at least 2 letters to search.</p>}
    </div>
  );

  const body = racks.isError ? (
    <Callout
      tone="critical"
      action={
        <Button variant="outline" size="sm" onClick={() => void racks.refetch()}>
          Try again
        </Button>
      }
    >
      {problemMessage(racks.error, "Couldn't load the racks.")}
    </Callout>
  ) : (
    <DataList
      items={list}
      getKey={(r) => r.id ?? ""}
      columns={columns(canManage, (id) => setEditingId(id), setOpen)}
      stacked={(r) => stacked(r, canManage, (id) => setEditingId(id), setOpen)}
      loading={racks.isPending}
      emptyTitle={filtered ? "No racks match." : "No racks yet. Add the first rack of a branch."}
      data-testid="rack-list"
    />
  );

  return (
    <>
      <ReportPage
        {...header}
        filters={filters}
        footer={
          <Pagination page={page} size={RACK_PAGE_SIZE} totalItems={racks.data?.totalItems ?? 0} totalPages={racks.data?.totalPages ?? 0} onPageChange={setPage} busy={racks.isFetching} noun="racks" />
        }
      >
        {body}
      </ReportPage>
      <FormSheet open={adding} title="Add rack" onClose={() => setAdding(false)}>
        <RackForm branches={branches} branchesNote={branchesNote} onDone={() => setAdding(false)} />
      </FormSheet>
      <FormSheet open={editingId !== null} title="Edit rack" onClose={() => setEditingId(null)}>
        {editing && <RackForm rack={editing} branches={branches} onDone={() => setEditingId(null)} />}
      </FormSheet>
      <FormSheet open={open !== null} title={`Rack ${open?.code ?? ""}`} onClose={() => setOpen(null)}>
        {open && <RackItems key={open.id} rack={open} canManage={canManage} />}
      </FormSheet>
    </>
  );
}

function ItemsButton({ rack, onOpen }: { rack: Rack; onOpen: (rack: Rack) => void }) {
  const n = rack.itemCount ?? 0;
  return (
    <Button variant="ghost" size="sm" onClick={() => onOpen(rack)} aria-label={`Medicines on rack ${rack.code}`}>
      {n === 1 ? "1 medicine" : `${n} medicines`}
    </Button>
  );
}

function EditButton({ rack, onEdit }: { rack: Rack; onEdit: (id: string) => void }) {
  return (
    <Button variant="ghost" size="sm" onClick={() => onEdit(rack.id ?? "")} aria-label={`Edit rack ${rack.code}`}>
      Edit
    </Button>
  );
}

const muted = (r: Rack) => (r.active ? "text-ink" : "text-ink-3");

function columns(canManage: boolean, onEdit: (id: string) => void, onOpen: (rack: Rack) => void): DataColumn<Rack>[] {
  const cols: DataColumn<Rack>[] = [
    { id: "code", header: "Code", track: "110px", cell: (r) => <span className={`font-mono text-[13px] font-medium ${muted(r)}`}>{r.code}</span> },
    {
      id: "name",
      header: "Name",
      track: "minmax(0,2fr)",
      cell: (r) => (
        <span className="flex min-w-0 flex-wrap items-center gap-2">
          <span className={`truncate text-[13.5px] ${muted(r)}`}>{r.name}</span>
          {!r.active && <Badge tint="slate">Inactive</Badge>}
        </span>
      ),
    },
    { id: "branch", header: "Branch", track: "minmax(0,1.2fr)", className: "truncate text-ink-2", cell: (r) => r.branchName },
    { id: "note", header: "Note", track: "minmax(0,1.6fr)", className: "truncate text-ink-3", cell: (r) => r.note ?? "" },
    { id: "items", header: "Medicines", track: "128px", cell: (r) => <ItemsButton rack={r} onOpen={onOpen} /> },
  ];
  if (canManage) cols.push({ id: "actions", header: <span className="sr-only">Actions</span>, track: "64px", className: "text-right", cell: (r) => <EditButton rack={r} onEdit={onEdit} /> });
  return cols;
}

function stacked(r: Rack, canManage: boolean, onEdit: (id: string) => void, onOpen: (rack: Rack) => void) {
  return (
    <>
      <span className="flex min-w-0 items-center gap-2">
        <span className={`font-mono text-[13px] font-medium ${muted(r)}`}>{r.code}</span>
        <span className={`min-w-0 flex-1 truncate text-[13.5px] ${muted(r)}`}>{r.name}</span>
        {!r.active && <Badge tint="slate">Inactive</Badge>}
        {canManage && <EditButton rack={r} onEdit={onEdit} />}
      </span>
      <span className="text-[12px] text-ink-3">
        {r.branchName}
        {r.note ? ` · ${r.note}` : ""}
      </span>
      <span>
        <ItemsButton rack={r} onOpen={onOpen} />
      </span>
    </>
  );
}
