"use client";

import { useState } from "react";
import { isApiError, type Category } from "@marunthagam/api-client";
import { Badge, Button, Callout, EmptyState, Skeleton } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useUpdateCategory } from "../queries";
import { groupTree, type StatusFilter } from "../utils";

/**
 * One kind of group (categories or therapeutic classes) as a two-level tree; add and rename open in the drawer (CategoriesScreen),
 * make-inactive / active is here. Groups are never deleted (catalog rule 3). The API refuses a third level, a parent made
 * inactive while sub-groups are active, and a duplicate name; its message is shown where it belongs.
 */
export function CategoryGroups({ kind, title, rows, loading, status, canManage, onAddChild, onRename }: { kind: string; title: string; rows: Category[] | undefined; loading: boolean; status: StatusFilter; canManage: boolean; onAddChild: (parent: Category) => void; onRename: (group: Category) => void }) {
  const [error, setError] = useState<string | null>(null);
  const update = useUpdateCategory();
  const tree = groupTree(rows ?? [], kind, status);

  const toggle = async (g: Category) => {
    setError(null);
    try {
      await update.mutateAsync({
        id: g.id ?? "",
        body: { name: g.name ?? "", active: !g.active, maxDiscountPct: g.maxDiscountPct ?? undefined },
        version: g.version ?? 0,
      });
    } catch (e) {
      setError(isApiError(e) && e.code === "COMMON_VERSION_CONFLICT" ? "Someone else changed this group. The list has been refreshed; try again." : problemMessage(e, "Couldn't save the change."));
    }
  };

  const slug = kind.toLowerCase();
  return (
    <section className="flex min-w-0 flex-col gap-3" data-testid={`groups-${slug}`} aria-label={title}>
      <h2 className="text-[13.5px] font-medium text-ink">{title}</h2>
      {error && <Callout tone="critical">{error}</Callout>}
      {loading ? (
        <Skeleton className="h-24 rounded-card" />
      ) : tree.length === 0 ? (
        <EmptyState title={`No ${title.toLowerCase()} yet.`} className="rounded-card shadow-[inset_0_0_0_1px_var(--line)]" />
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]">
          {tree.map(({ group, children }) => (
            <li key={group.id} className="flex flex-col gap-1 px-4 py-2">
              <GroupRow group={group} canManage={canManage} onRename={() => onRename(group)} onToggle={() => void toggle(group)} onAddChild={group.active ? () => onAddChild(group) : undefined} />
              {children.length > 0 && (
                <ul className="ml-4 flex flex-col gap-1 border-l border-line pl-3">
                  {children.map((c) => (
                    <li key={c.id}>
                      <GroupRow group={c} canManage={canManage} onRename={() => onRename(c)} onToggle={() => void toggle(c)} />
                    </li>
                  ))}
                </ul>
              )}
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}

function GroupRow({ group, canManage, onRename, onToggle, onAddChild }: { group: Category; canManage: boolean; onRename: () => void; onToggle: () => void; onAddChild?: () => void }) {
  return (
    <div className="flex min-h-8 flex-wrap items-center gap-x-3 gap-y-1">
      <span className={group.active ? "text-[13.5px] text-ink" : "text-[13.5px] text-ink-3"}>{group.name}</span>
      {group.maxDiscountPct && <Badge tint="blue">Max discount {group.maxDiscountPct}%</Badge>}
      {!group.active && <Badge tint="slate">Inactive</Badge>}
      {canManage && (
        <span className="ml-auto flex items-center gap-1">
          {onAddChild && (
            <Button variant="ghost" size="sm" onClick={onAddChild}>
              Add sub-group
            </Button>
          )}
          <Button variant="ghost" size="sm" onClick={onRename} aria-label={`${group.kind === "CATEGORY" ? "Edit" : "Rename"} ${group.name}`}>
            {group.kind === "CATEGORY" ? "Edit" : "Rename"}
          </Button>
          <Button variant="ghost" size="sm" onClick={onToggle}>
            {group.active ? "Make inactive" : "Make active"}
          </Button>
        </span>
      )}
    </div>
  );
}
