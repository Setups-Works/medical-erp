"use client";

import { useState } from "react";
import { isApiError, type ReorderLevel } from "@marunthagam/api-client";
import { Button, Callout, ConfirmDialog, DataList, Pagination, type DataColumn } from "@marunthagam/ui";
import { FormSheet } from "@/components/FormSheet";
import { problemMessage } from "@/lib/problem";
import { LEVEL_PAGE_SIZE, useRemoveReorderLevel, useReorderLevels } from "../queries";
import { optionalQtyText, formatQty, type BranchChoice } from "../utils";
import { ReorderLevelForm } from "./ReorderLevelForm";

const levelKey = (l: Pick<ReorderLevel, "itemId" | "branchId">) => `${l.itemId}|${l.branchId}`;

/**
 * The "Reorder levels" tab of Low stock: every level that is set (by medicine, then branch), with Edit and Remove when the
 * person has inventory.reorder.manage. Edit opens the same drawer as Set reorder level, with the medicine and branch fixed.
 * Remove asks first; the medicine then no longer appears on Low stock for that branch. A stale version (409) reloads the
 * list and asks again; a level someone already removed (404) just closes the question.
 */
export function ReorderLevelsPanel({ q, branchId, canManage, branches, branchesNote }: { q?: string; branchId?: string; canManage: boolean; branches: readonly BranchChoice[]; branchesNote?: string }) {
  const [page, setPage] = useState(0);
  const levels = useReorderLevels({ q, branchId }, page);
  const remove = useRemoveReorderLevel();
  const [editingKey, setEditingKey] = useState<string | null>(null);
  const [removingKey, setRemovingKey] = useState<string | null>(null);
  const [removeError, setRemoveError] = useState<string | null>(null);
  const list = levels.data?.items ?? [];
  const editing = list.find((l) => levelKey(l) === editingKey);
  const removing = list.find((l) => levelKey(l) === removingKey);

  const confirmRemove = async () => {
    if (!removing) return;
    setRemoveError(null);
    try {
      await remove.mutateAsync({ itemId: removing.itemId ?? "", branchId: removing.branchId ?? "", version: removing.version ?? 0 });
      setRemovingKey(null);
    } catch (e) {
      if (isApiError(e) && e.code === "INVENTORY_REORDER_LEVEL_NOT_FOUND") setRemovingKey(null);
      else if (isApiError(e) && e.code === "COMMON_VERSION_CONFLICT") setRemoveError("Someone else changed this level just now. It has been reloaded; check it and remove it again.");
      else setRemoveError(problemMessage(e, "Couldn't remove the level."));
    }
  };

  const columns: DataColumn<ReorderLevel>[] = [
    {
      id: "item",
      header: "Medicine",
      track: "minmax(0,2fr)",
      cell: (l) => (
        <>
          <span className="block truncate text-[13.5px] font-medium text-ink">{l.itemName}</span>
          <span className="block font-mono text-[12px] text-ink-3">{l.itemCode}</span>
        </>
      ),
    },
    { id: "branch", header: "Branch", track: "minmax(0,1fr)", className: "truncate text-ink-2", cell: (l) => l.branchName },
    { id: "min", header: "Minimum", track: "90px", className: "text-right tabular-nums", cell: (l) => formatQty(l.minQty) || "0" },
    { id: "max", header: "Maximum", track: "90px", className: "text-right tabular-nums text-ink-2", cell: (l) => optionalQtyText(l.maxQty) },
    { id: "reorder", header: "Reorder qty", track: "100px", className: "text-right tabular-nums text-ink-2", cell: (l) => optionalQtyText(l.reorderQty) },
  ];
  if (canManage) columns.push({ id: "actions", header: <span className="sr-only">Actions</span>, track: "150px", className: "flex justify-end gap-1", cell: (l) => <Actions level={l} onEdit={setEditingKey} onRemove={(k) => { setRemoveError(null); setRemovingKey(k); }} /> });

  const body = levels.isError ? (
    <Callout
      tone="critical"
      action={
        <Button variant="outline" size="sm" onClick={() => void levels.refetch()} data-testid="levels-retry">
          Try again
        </Button>
      }
    >
      {problemMessage(levels.error, "Couldn't load the reorder levels.")}
    </Callout>
  ) : (
    <DataList
      items={list}
      getKey={levelKey}
      columns={columns}
      stacked={(l) => stacked(l, canManage, setEditingKey, (k) => { setRemoveError(null); setRemovingKey(k); })}
      loading={levels.isPending}
      emptyTitle={q || branchId ? "No levels match." : "No reorder levels are set yet."}
      data-testid="levels-list"
    />
  );

  return (
    <div className="flex flex-col gap-3">
      {body}
      <Pagination page={page} size={LEVEL_PAGE_SIZE} totalItems={levels.data?.totalItems ?? 0} totalPages={levels.data?.totalPages ?? 0} onPageChange={setPage} busy={levels.isFetching} noun="levels" />
      <FormSheet open={editingKey !== null} title="Change reorder level" onClose={() => setEditingKey(null)}>
        {editing ? <ReorderLevelForm level={editing} branches={branches} branchesNote={branchesNote} onDone={() => setEditingKey(null)} /> : <Callout tone="warning">This level no longer exists. Close this and reload the list.</Callout>}
      </FormSheet>
      <ConfirmDialog
        open={removingKey !== null && Boolean(removing)}
        onOpenChange={(o) => !o && setRemovingKey(null)}
        title="Remove reorder level"
        description={
          <>
            {removing?.itemName} will no longer appear on Low stock for {removing?.branchName}. You can set a level again later.
            {removeError && (
              <span className="mt-2 block text-critical" role="alert" data-testid="level-remove-error">
                {removeError}
              </span>
            )}
          </>
        }
        confirmLabel="Remove level"
        tone="destructive"
        pending={remove.isPending}
        onConfirm={() => void confirmRemove()}
      />
    </div>
  );
}

function Actions({ level, onEdit, onRemove }: { level: ReorderLevel; onEdit: (k: string) => void; onRemove: (k: string) => void }) {
  return (
    <>
      <Button variant="ghost" size="sm" onClick={() => onEdit(levelKey(level))} aria-label={`Edit level of ${level.itemName} at ${level.branchName}`} data-testid="level-edit">
        Edit
      </Button>
      <Button variant="ghost" size="sm" onClick={() => onRemove(levelKey(level))} aria-label={`Remove level of ${level.itemName} at ${level.branchName}`} data-testid="level-remove">
        Remove
      </Button>
    </>
  );
}

function stacked(l: ReorderLevel, canManage: boolean, onEdit: (k: string) => void, onRemove: (k: string) => void) {
  return (
    <>
      <span className="flex min-w-0 items-center gap-2">
        <span className="min-w-0 flex-1 truncate text-[13.5px] font-medium text-ink">{l.itemName}</span>
        {canManage && <Actions level={l} onEdit={onEdit} onRemove={onRemove} />}
      </span>
      <span className="flex flex-wrap items-center gap-x-3 gap-y-1 text-[12px] text-ink-3">
        <span className="font-mono">{l.itemCode}</span>
        <span>{l.branchName}</span>
        <span className="tabular-nums">
          Min {formatQty(l.minQty) || "0"} · Max {optionalQtyText(l.maxQty)} · Reorder {optionalQtyText(l.reorderQty)}
        </span>
      </span>
    </>
  );
}
