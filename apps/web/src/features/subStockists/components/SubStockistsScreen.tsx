"use client";

import { useEffect, useState } from "react";
import type { SubStockist } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataList, FilterBar, Field, PageHeader, Pagination, SearchInput, Select, formatDate, type DataColumn } from "@marunthagam/ui";
import { searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { SUB_PAGE_SIZE, useSubStockists } from "../queries";
import { ProfileDialog } from "./ProfileDialog";
import { SubStockistDetail } from "./SubStockistDetail";

const STATUS = [
  { value: "active", label: "Active" },
  { value: "inactive", label: "Inactive" },
  { value: "all", label: "All" },
];

const header = { eyebrow: "Wholesale", title: "Sub-stockists", description: "Stock sent to sub-stockists, what they sold onwards, their claims and settlements." };

/**
 * Sub-stockists (/wholesale/sub-stockists, WHS-18). Needs sales.substockist.view; sales.substockist.manage adds, records
 * and settles. Keyboard: "/" focuses search, rows are buttons, Esc closes a dialog.
 */
export function SubStockistsScreen() {
  const permissions = usePermissions();
  const allowed = permissions.has("sales.substockist.view");
  const canManage = permissions.has("sales.substockist.manage");
  const [status, setStatus] = useState("active");
  const [search, setSearch] = useState("");
  const [page, setPage] = useState(0);
  const [open, setOpen] = useState<SubStockist | null>(null);
  const [adding, setAdding] = useState(false);
  const q = searchTerm(useDebouncedValue(search));
  useEffect(() => setPage(0), [q, status]);
  const list = useSubStockists({ q, active: status === "all" ? undefined : status === "active" }, page, allowed);

  if (!permissions.isPending && !permissions.isError && !allowed)
    return (
      <div className="flex flex-col gap-4">
        <PageHeader {...header} />
        <Callout tone="warning">You don&rsquo;t have permission to see sub-stockists. Ask the business owner if you need it.</Callout>
      </div>
    );

  if (open) return <SubStockistDetail subStockist={open} canManage={canManage} onBack={() => setOpen(null)} onChanged={setOpen} />;

  return (
    <div className="flex flex-col gap-4">
      <PageHeader
        {...header}
        actions={
          canManage ? (
            <Button onClick={() => setAdding(true)} data-testid="substockist-add">
              Add sub-stockist
            </Button>
          ) : undefined
        }
      />
      <SearchInput value={search} onChange={setSearch} placeholder="Search name or territory" label="Search sub-stockists" data-testid="substockist-search" />
      <FilterBar
        onClear={() => {
          setStatus("active");
          setSearch("");
        }}
        canClear={status !== "active" || Boolean(search)}
      >
        <Field label="Status">
          <Select value={status} onValueChange={setStatus} options={STATUS} />
        </Field>
      </FilterBar>
      {list.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void list.refetch()}>Try again</Button>}>
          {problemMessage(list.error, "Couldn't load the sub-stockists.")}
        </Callout>
      ) : (
        <DataList
          items={list.data?.items ?? []}
          getKey={(s) => s.id ?? ""}
          columns={COLUMNS}
          stacked={stacked}
          onSelect={setOpen}
          loading={list.isPending}
          emptyTitle={q ? "No sub-stockist matches." : "No sub-stockists yet."}
          data-testid="substockist-list"
        />
      )}
      <Pagination page={page} size={SUB_PAGE_SIZE} totalItems={list.data?.totalItems ?? 0} totalPages={list.data?.totalPages ?? 0} onPageChange={setPage} busy={list.isFetching} noun="sub-stockists" />
      {adding && <ProfileDialog subStockist={null} onClose={() => setAdding(false)} onSaved={setOpen} />}
    </div>
  );
}

const commission = (s: SubStockist) => (s.commissionPercent == null ? "None" : `${s.commissionPercent}%`);

const COLUMNS: DataColumn<SubStockist>[] = [
  { id: "name", header: "Sub-stockist", track: "minmax(0,1.6fr)", cell: (s) => <span className="block truncate text-[13.5px] font-medium text-ink">{s.name}</span> },
  { id: "territory", header: "Territory", track: "minmax(0,1.2fr)", cell: (s) => <span className="block truncate text-ink-2">{s.territory ?? "—"}</span> },
  { id: "since", header: "Since", track: "minmax(0,0.9fr)", cell: (s) => <span className="tabular-nums text-ink-2">{formatDate(s.startDate)}</span> },
  { id: "commission", header: "Commission", track: "minmax(0,0.8fr)", cell: (s) => <span className="tabular-nums text-ink-2">{commission(s)}</span> },
  { id: "status", header: "Status", track: "100px", cell: (s) => <Badge tint={s.active ? "green" : "slate"}>{s.active ? "Active" : "Inactive"}</Badge> },
];

function stacked(s: SubStockist) {
  return (
    <>
      <span className="truncate text-[13.5px] font-medium text-ink">{s.name}</span>
      <span className="text-[12px] text-ink-3">{[s.territory, `since ${formatDate(s.startDate)}`, `commission ${commission(s)}`, s.active ? null : "Inactive"].filter(Boolean).join(" · ")}</span>
    </>
  );
}
