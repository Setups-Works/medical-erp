"use client";

import Link from "next/link";
import { useMemo, useState } from "react";
import { Badge, Button, Callout, ConfirmDialog, Input, ReportPage, Segmented, Skeleton } from "@marunthagam/ui";
import type { LedgerGroup } from "@marunthagam/api-client";
import { FormSheet } from "@/components/FormSheet";
import { NameForm, type Target } from "@/features/onboarding/components/ChartSection";
import { useChart, useDeleteGroup } from "@/features/onboarding/booksQueries";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { BooksGate } from "./BooksGate";
import { MoveGroupForm } from "./MoveGroupForm";

const ANY = "ANY";
const TITLES = { rename: "Rename the group", "add-group": "Add a sub-group" };
type Node = { group: LedgerGroup; depth: number; ledgers: number };

/** Depth-first rows of the group tree: a group, then its sub-groups, in the order the chart gives them. Orphans (a parent not in the list) show at the top. */
function flatten(groups: LedgerGroup[], ledgers: { groupId?: string }[]): Node[] {
  const ids = new Set(groups.map((g) => g.id));
  const byParent = new Map<string, LedgerGroup[]>();
  for (const g of groups) {
    const key = g.parentId && ids.has(g.parentId) ? g.parentId : "";
    byParent.set(key, [...(byParent.get(key) ?? []), g]);
  }
  const out: Node[] = [];
  const walk = (parent: string, depth: number) => {
    for (const g of byParent.get(parent) ?? []) {
      out.push({ group: g, depth, ledgers: ledgers.filter((l) => l.groupId === g.id).length + (g.partyLedgers ?? 0) });
      walk(g.id ?? "", depth + 1);
    }
  };
  walk("", 0);
  return out;
}

/**
 * Ledger groups (/finance/account-groups, ACX-14): the chart-of-accounts tree, the five natures (asset, liability, equity, income, expense) with their groups
 * and sub-groups, how many ledgers each holds, and which group is the system's (it can be renamed but never removed). A sub-group of your own can be added under
 * any group, renamed, moved under another group of the same kind, and deleted once it is empty. Search by name, filter by nature. Needs accounting.books.view; adding and renaming need accounting.ledger.manage.
 */
export function LedgerGroupsScreen() {
  const permissions = usePermissions();
  const canView = permissions.has("accounting.books.view");
  const canManage = permissions.has("accounting.ledger.manage");
  const chart = useChart(canView);
  const [text, setText] = useState("");
  const q = useDebouncedValue(text.trim().length >= 2 ? text.trim().toLowerCase() : "");
  const [nature, setNature] = useState(ANY);
  const [target, setTarget] = useState<Target | null>(null);
  const [moving, setMoving] = useState<LedgerGroup | null>(null);
  const [deleting, setDeleting] = useState<LedgerGroup | null>(null);
  const remove = useDeleteGroup();
  const groups = chart.data?.groups ?? [];
  const natures = useMemo(() => [...new Set(groups.map((g) => g.nature ?? ""))].filter(Boolean), [groups]);
  const nodes = useMemo(() => flatten(groups, chart.data?.ledgers ?? []), [groups, chart.data?.ledgers]);
  const shown = nodes.filter((n) => (nature === ANY || n.group.nature === nature) && (!q || (n.group.name ?? "").toLowerCase().includes(q)));
  const header = { eyebrow: "Finance", title: "Ledger groups", description: "The chart of accounts as a tree: groups and sub-groups under asset, liability, equity, income and expense." };
  return (
    <ReportPage {...header}>
      <BooksGate>
        <div className="flex flex-col gap-3" data-testid="ledger-groups">
          <div className="flex flex-col gap-2 sm:flex-row sm:flex-wrap sm:items-center">
            <Input value={text} onChange={(e) => setText(e.target.value)} placeholder="Search a group" aria-label="Search groups" className="sm:max-w-xs" data-testid="group-search" />
            <Segmented aria-label="Nature" value={nature} onValueChange={setNature} options={[{ value: ANY, label: "All" }, ...natures.map((n) => ({ value: n, label: n.charAt(0) + n.slice(1).toLowerCase() }))]} />
          </div>
          {chart.isError ? (
            <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void chart.refetch()}>Try again</Button>}>{problemMessage(chart.error, "Couldn't load the ledger groups.")}</Callout>
          ) : chart.isPending ? (
            <Skeleton className="h-40" />
          ) : shown.length === 0 ? (
            <p className="text-[13px] text-ink-3" data-testid="groups-empty">No group matches.</p>
          ) : (
            <ul className="flex flex-col divide-y divide-line rounded-tile shadow-[inset_0_0_0_1px_var(--line)]" data-testid="group-tree">
              {shown.map(({ group: g, depth, ledgers }) => (
                <li key={g.id} className="flex flex-wrap items-center gap-x-3 gap-y-1 px-4 py-2" style={{ paddingLeft: `${1 + Math.min(depth, 6) * 1.25}rem` }} data-testid="group-row">
                  <span className="min-w-0 flex-1 basis-48 truncate text-[13.5px] text-ink">{g.name}</span>
                  <Badge tint="slate">{(g.nature ?? "").toLowerCase()}</Badge>
                  {g.system ? <Badge tint="blue">System</Badge> : <Badge tint="green">Yours</Badge>}
                  <span className="text-[12.5px] tabular-nums text-ink-3">{ledgers} ledger{ledgers === 1 ? "" : "s"}</span>
                  <Link href="/finance/accounts/" className="text-[12.5px] text-ink-2 underline underline-offset-4">Ledgers</Link>
                  {canManage && (
                    <span className="flex flex-wrap gap-2">
                      <Button variant="outline" size="sm" aria-label={`Add a sub-group to ${g.name}`} onClick={() => setTarget({ do: "add-group", id: g.id ?? "", name: g.name ?? "", nature: g.nature ?? "" })} data-testid="group-add">Add sub-group</Button>
                      <Button variant="outline" size="sm" aria-label={`Rename ${g.name}`} onClick={() => setTarget({ do: "rename", kind: "group", id: g.id ?? "", name: g.name ?? "" })} data-testid="group-rename">Rename</Button>
                      {!g.system && <Button variant="outline" size="sm" aria-label={`Move ${g.name}`} onClick={() => setMoving(g)} data-testid="group-move">Move</Button>}
                      {!g.system && ledgers === 0 && !groups.some((x) => x.parentId === g.id) && <Button variant="ghost" size="sm" aria-label={`Delete ${g.name}`} onClick={() => { remove.reset(); setDeleting(g); }} data-testid="group-delete">Delete</Button>}
                    </span>
                  )}
                </li>
              ))}
            </ul>
          )}
          <p className="text-[12.5px] text-ink-3">The system&rsquo;s groups can be renamed but never removed; a group of yours can move under another group of the same kind, and can be deleted once it has no ledgers or sub-groups.</p>
        </div>
      </BooksGate>
      <FormSheet open={target !== null} title={target && target.do !== "opening" && target.do !== "add-ledger" ? TITLES[target.do] : ""} onClose={() => setTarget(null)}>
        {target && target.do !== "opening" && <NameForm target={target} onDone={() => setTarget(null)} />}
      </FormSheet>
      <FormSheet open={moving !== null} title={`Move ${moving?.name ?? ""}`} onClose={() => setMoving(null)}>
        {moving && <MoveGroupForm group={moving} groups={groups} onDone={() => setMoving(null)} />}
      </FormSheet>
      <ConfirmDialog
        open={deleting !== null}
        onOpenChange={(o) => !o && setDeleting(null)}
        title={`Delete ${deleting?.name ?? "this group"}?`}
        description={remove.isError ? problemMessage(remove.error, "Couldn't delete the group.") : "The group is empty, so no ledger or figure changes."}
        confirmLabel="Delete"
        tone="destructive"
        pending={remove.isPending}
        onConfirm={() => remove.mutate(deleting?.id ?? "", { onSuccess: () => setDeleting(null) })}
      />
    </ReportPage>
  );
}
