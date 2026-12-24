"use client";

import { useState } from "react";
import { isApiError, type BatchCategory } from "@marunthagam/api-client";
import { Badge, Button, Callout, ConfirmDialog, DataList, Pagination, ReportPage, SearchInput, Tabs, TabsList, TabsTrigger, type DataColumn } from "@marunthagam/ui";
import { searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { BATCH_CATEGORY_PAGE_SIZE, useBatchCategories, useUpdateBatchCategory } from "../queries";
import { BATCH_CATEGORY_MANAGE, BATCH_CATEGORY_VIEW, isSearchTooShort } from "../utils";
import { BatchCategoryDialog } from "./BatchCategoryDialog";
import { StockByCategoryCard } from "./StockByCategoryCard";

type Status = "ACTIVE" | "INACTIVE";

/**
 * Batch categories (/masters/batch-categories, IJX-03): the groups a pharmacy makes for its batches, such as cold chain or
 * high value. Active / Inactive tabs with counts, search by code or name, server paging. Add and edit in a dialog (the code
 * is fixed once saved); a category is switched off and on again after a confirmation, never deleted. Needs
 * inventory.batchcategory.view to open and .manage to change. A batch is given its category on Batch details; this page
 * also shows the stock by category (inventory.stock.view). "Esc" clears the search or closes the dialog.
 */
export function BatchCategoriesScreen() {
  const permissions = usePermissions();
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [status, setStatus] = useState<Status>("ACTIVE");
  const [page, setPage] = useState(0);
  const [adding, setAdding] = useState(false);
  const [editingId, setEditingId] = useState<string | null>(null);
  const [switching, setSwitching] = useState<BatchCategory | null>(null);
  const [switchError, setSwitchError] = useState<string | null>(null);
  const update = useUpdateBatchCategory();
  const canView = permissions.has(BATCH_CATEGORY_VIEW);
  const canManage = permissions.has(BATCH_CATEGORY_MANAGE);
  const denied = !permissions.isPending && !permissions.isError && !canView;
  const categories = useBatchCategories({ q, active: status === "ACTIVE" }, page, !denied);

  const header = {
    eyebrow: "Masters",
    title: "Batch categories",
    description: "Cold chain, high value and other batch groups.",
    actions: !denied && canManage ? <Button onClick={() => setAdding(true)} data-testid="add-batch-category">Add category</Button> : undefined,
  };
  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see batch categories. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }

  const list = categories.data?.items ?? [];
  const counts = categories.data?.counts;
  const editing = list.find((c) => c.id === editingId);
  const reset = <T,>(set: (v: T) => void) => (v: T) => {
    set(v);
    setPage(0);
  };
  const tabLabel = (name: string, n: number | undefined) => (n === undefined ? name : `${name} (${n})`);
  const everything = (counts?.activeCount ?? 0) + (counts?.inactiveCount ?? 0);
  const emptyTitle = q ? "No batch categories match." : everything === 0 ? "No batch categories yet." : status === "ACTIVE" ? "No active batch categories." : "No inactive batch categories.";

  const closeSwitch = () => {
    setSwitching(null);
    setSwitchError(null);
  };
  const confirmSwitch = async () => {
    if (!switching) return;
    setSwitchError(null);
    try {
      await update.mutateAsync({ id: switching.id ?? "", body: { name: switching.name ?? "", description: switching.description, active: !switching.active }, version: switching.version ?? 0 });
      closeSwitch();
    } catch (e) {
      setSwitchError(isApiError(e) && e.code === "COMMON_VERSION_CONFLICT" ? "Someone else changed this category. The list has been refreshed; try again." : problemMessage(e));
    }
  };

  const filters = (
    <div className="flex flex-col gap-3">
      <div className="flex flex-col gap-2">
        <SearchInput value={search} onChange={reset(setSearch)} placeholder="Search code or name" label="Search batch categories" data-testid="batch-category-search" />
        {isSearchTooShort(search) && <p className="text-[12.5px] text-ink-3">Type at least 2 letters to search.</p>}
      </div>
      <Tabs value={status} onValueChange={(v) => reset(setStatus)(v as Status)}>
        <TabsList aria-label="Status">
          <TabsTrigger value="ACTIVE" data-testid="tab-active">
            {tabLabel("Active", counts?.activeCount)}
          </TabsTrigger>
          <TabsTrigger value="INACTIVE" data-testid="tab-inactive">
            {tabLabel("Inactive", counts?.inactiveCount)}
          </TabsTrigger>
        </TabsList>
      </Tabs>
    </div>
  );

  const body = categories.isError ? (
    <Callout
      tone="critical"
      action={
        <Button variant="outline" size="sm" onClick={() => void categories.refetch()}>
          Try again
        </Button>
      }
    >
      {problemMessage(categories.error, "Couldn't load the batch categories.")}
    </Callout>
  ) : (
    <DataList
      items={list}
      getKey={(c) => c.id ?? ""}
      columns={columns(canManage, setEditingId, setSwitching)}
      stacked={(c) => stacked(c, canManage, setEditingId, setSwitching)}
      loading={categories.isPending}
      emptyTitle={emptyTitle}
      data-testid="batch-category-list"
    />
  );

  return (
    <>
      <ReportPage
        {...header}
        filters={filters}
        footer={<Pagination page={page} size={BATCH_CATEGORY_PAGE_SIZE} totalItems={categories.data?.totalItems ?? 0} totalPages={categories.data?.totalPages ?? 0} onPageChange={setPage} busy={categories.isFetching} noun="batch categories" />}
      >
        {body}
        <div className="mt-6">
          <StockByCategoryCard />
        </div>
      </ReportPage>
      {adding && <BatchCategoryDialog onClose={() => setAdding(false)} />}
      {editing && <BatchCategoryDialog category={editing} onClose={() => setEditingId(null)} />}
      <ConfirmDialog
        open={switching !== null}
        onOpenChange={(o) => !o && closeSwitch()}
        title={switching?.active ? `Deactivate ${switching.name}?` : `Make ${switching?.name ?? "this category"} active again?`}
        description={
          <>
            {switching?.active ? "It moves to the Inactive tab and can no longer be chosen for new batches. Nothing is deleted, and you can make it active again at any time." : "It moves back to the Active tab."}
            {switchError && <span className="mt-2 block text-critical">{switchError}</span>}
          </>
        }
        confirmLabel={switching?.active ? "Deactivate" : "Make active"}
        tone={switching?.active ? "destructive" : "default"}
        pending={update.isPending}
        onConfirm={() => void confirmSwitch()}
      />
    </>
  );
}

type Handlers = { onEdit: (id: string) => void; onSwitch: (c: BatchCategory) => void };

function Actions({ c, h }: { c: BatchCategory; h: Handlers }) {
  return (
    <span className="flex items-center justify-end gap-1">
      <Button variant="ghost" size="sm" onClick={() => h.onEdit(c.id ?? "")} aria-label={`Edit ${c.name}`}>
        Edit
      </Button>
      <Button variant="ghost" size="sm" onClick={() => h.onSwitch(c)} aria-label={`${c.active ? "Deactivate" : "Reactivate"} ${c.name}`}>
        {c.active ? "Deactivate" : "Reactivate"}
      </Button>
    </span>
  );
}

const muted = (c: BatchCategory) => (c.active ? "text-ink" : "text-ink-3");

function columns(canManage: boolean, onEdit: (id: string) => void, onSwitch: (c: BatchCategory) => void): DataColumn<BatchCategory>[] {
  const cols: DataColumn<BatchCategory>[] = [
    { id: "code", header: "Code", track: "150px", cell: (c) => <span className={`truncate font-mono text-[13px] font-medium ${muted(c)}`}>{c.code}</span> },
    {
      id: "name",
      header: "Name",
      track: "minmax(0,1.5fr)",
      cell: (c) => (
        <span className="flex min-w-0 flex-wrap items-center gap-2">
          <span className={`truncate text-[13.5px] ${muted(c)}`}>{c.name}</span>
          {!c.active && <Badge tint="slate">Inactive</Badge>}
        </span>
      ),
    },
    { id: "description", header: "Description", track: "minmax(0,2fr)", className: "truncate text-ink-3", cell: (c) => c.description ?? "" },
  ];
  if (canManage) cols.push({ id: "actions", header: <span className="sr-only">Actions</span>, track: "190px", className: "text-right", cell: (c) => <Actions c={c} h={{ onEdit, onSwitch }} /> });
  return cols;
}

function stacked(c: BatchCategory, canManage: boolean, onEdit: (id: string) => void, onSwitch: (c: BatchCategory) => void) {
  return (
    <>
      <span className="flex min-w-0 items-center gap-2">
        <span className={`font-mono text-[13px] font-medium ${muted(c)}`}>{c.code}</span>
        <span className={`min-w-0 flex-1 truncate text-[13.5px] ${muted(c)}`}>{c.name}</span>
        {!c.active && <Badge tint="slate">Inactive</Badge>}
      </span>
      {c.description && <span className="text-[12px] text-ink-3">{c.description}</span>}
      {canManage && <Actions c={c} h={{ onEdit, onSwitch }} />}
    </>
  );
}
