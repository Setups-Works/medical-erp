"use client";

import { useEffect, useState } from "react";
import type { SalesTarget } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataList, DatePicker, Field, FilterBar, PageHeader, Pagination, Progress, SearchInput, Select, Tabs, TabsContent, TabsList, TabsTrigger, formatDate, formatMoney, isoDateInZone, type DataColumn } from "@marunthagam/ui";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { TARGET_PAGE_SIZE, useSalesTargets } from "../queries";
import { NONE, SCOPE_OPTIONS, amountText, scopeLabel, stateBadge, type TargetScope } from "../utils";
import { LeaderboardTab } from "./LeaderboardTab";
import { TargetDialog } from "./TargetDialog";

const BUSINESS_ZONE = "Asia/Kolkata";

/** First and last day of the month a yyyy-MM-dd day is in. */
function monthOf(day: string): { from: string; to: string } {
  const [y = 0, m = 0] = day.split("-").map(Number);
  return { from: `${day.slice(0, 7)}-01`, to: new Date(Date.UTC(y, m, 0)).toISOString().slice(0, 10) };
}

/**
 * Sales targets (/wholesale/targets, WHS-22): targets for a salesman, an area, a company or a medicine with what is sold
 * so far and the incentive it pays, and a leaderboard of the salesmen. Opens on this month. Needs sales.target.view;
 * sales.target.manage adds, changes and removes. Keyboard: "/" focuses search, rows are buttons, Esc closes the dialog.
 */
export function SalesTargetsScreen() {
  const permissions = usePermissions();
  const allowed = permissions.has("sales.target.view");
  const canManage = permissions.has("sales.target.manage");
  const month = monthOf(isoDateInZone(BUSINESS_ZONE));
  const [tab, setTab] = useState("targets");
  const [from, setFrom] = useState(month.from);
  const [to, setTo] = useState(month.to);
  const [scope, setScope] = useState<string>(NONE);
  const [search, setSearch] = useState("");
  const [page, setPage] = useState(0);
  const [dialog, setDialog] = useState<{ target: SalesTarget | null } | null>(null);
  const q = searchTerm(useDebouncedValue(search));
  useEffect(() => setPage(0), [q, scope, from, to]);
  const rangeBad = Boolean(from && to && from > to);
  const ready = allowed && !rangeBad;
  const targets = useSalesTargets({ from: from || undefined, to: to || undefined, scope: scope === NONE ? undefined : (scope as TargetScope), q }, page, ready);
  const header = { eyebrow: "Wholesale", title: "Sales targets", description: "What each salesman, area, company or medicine should sell, and how far it is." };

  if (!permissions.isPending && !permissions.isError && !allowed)
    return (
      <div className="flex flex-col gap-4">
        <PageHeader {...header} />
        <Callout tone="warning">You don&rsquo;t have permission to see sales targets. Ask the business owner if you need it.</Callout>
      </div>
    );

  const filtered = Boolean(q) || scope !== NONE;
  const isThisMonth = from === month.from && to === month.to;
  return (
    <div className="flex flex-col gap-4">
      <PageHeader
        {...header}
        actions={
          canManage ? (
            <Button onClick={() => setDialog({ target: null })} data-testid="target-add">
              Set a target
            </Button>
          ) : undefined
        }
      />
      <Tabs value={tab} onValueChange={setTab}>
        <TabsList aria-label="Sales targets">
          <TabsTrigger value="targets">Targets</TabsTrigger>
          <TabsTrigger value="leaderboard">Leaderboard</TabsTrigger>
        </TabsList>
        <div className="mt-4 flex flex-col gap-3">
          {tab === "targets" && <SearchInput value={search} onChange={setSearch} placeholder="Search salesman, area, company or medicine" label="Search targets" data-testid="target-search" />}
          {tab === "targets" && search.trim().length > 0 && search.trim().length < MIN_SEARCH && <p className="text-[12.5px] text-ink-3">Type at least {MIN_SEARCH} letters to search.</p>}
          <FilterBar
            onClear={() => {
              setFrom(month.from);
              setTo(month.to);
              setScope(NONE);
              setSearch("");
            }}
            canClear={filtered || !isThisMonth}
          >
            <Field label="From" error={rangeBad ? "From must be on or before To." : undefined}>
              <DatePicker value={from} onChange={setFrom} max={to || undefined} placeholder="This month" />
            </Field>
            <Field label="To">
              <DatePicker value={to} onChange={setTo} min={from || undefined} placeholder="End of the month" />
            </Field>
            {tab === "targets" && (
              <Field label="Target for">
                <Select value={scope} onValueChange={setScope} options={[{ value: NONE, label: "Everything" }, ...SCOPE_OPTIONS]} />
              </Field>
            )}
          </FilterBar>
        </div>
        <TabsContent value="targets">
          <div className="mt-4 flex flex-col gap-3">
            {targets.isError ? (
              <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void targets.refetch()}>Try again</Button>}>
                {problemMessage(targets.error, "Couldn't load the targets.")}
              </Callout>
            ) : (
              <DataList
                items={rangeBad ? [] : (targets.data?.items ?? [])}
                getKey={(t) => t.id ?? ""}
                columns={COLUMNS}
                stacked={stacked}
                onSelect={canManage ? (target) => setDialog({ target }) : undefined}
                loading={ready && targets.isPending}
                emptyTitle={filtered ? "No target matches." : "No targets in these dates."}
                data-testid="target-list"
              />
            )}
            <Pagination page={page} size={TARGET_PAGE_SIZE} totalItems={targets.data?.totalItems ?? 0} totalPages={targets.data?.totalPages ?? 0} onPageChange={setPage} busy={targets.isFetching} noun="targets" />
          </div>
        </TabsContent>
        <TabsContent value="leaderboard">
          <div className="mt-4">
            <LeaderboardTab from={from || undefined} to={to || undefined} enabled={ready && tab === "leaderboard"} />
          </div>
        </TabsContent>
      </Tabs>
      {dialog && <TargetDialog target={dialog.target} from={from || month.from} to={to || month.to} onClose={() => setDialog(null)} />}
    </div>
  );
}

const about = (t: SalesTarget) => [scopeLabel(t.scope), t.scope === "SALESMAN" ? undefined : t.salesmanName, t.branchName].filter(Boolean).join(" · ");
const dates = (t: SalesTarget) => `${formatDate(t.from)} – ${formatDate(t.to)}`;
const incentive = (t: SalesTarget) => (t.incentive == null ? "None" : formatMoney(t.incentive));

function StateBadge({ target }: { target: SalesTarget }) {
  const badge = stateBadge(target.state);
  return <Badge tint={badge.tint}>{badge.label}</Badge>;
}

function Achieved({ target }: { target: SalesTarget }) {
  return (
    <span className="flex min-w-0 flex-col gap-1">
      <span className="text-[13px] tabular-nums text-ink">
        {amountText(target.achieved, target.measure)} <span className="text-ink-3">({target.percent}%)</span>
      </span>
      <Progress value={Math.min(100, Number(target.percent))} label={`${target.name}: achieved`} />
    </span>
  );
}

const COLUMNS: DataColumn<SalesTarget>[] = [
  {
    id: "name",
    header: "Target for",
    track: "minmax(0,1.5fr)",
    cell: (t) => (
      <>
        <span className="block truncate text-[13.5px] font-medium text-ink">{t.name}</span>
        <span className="block truncate text-[12px] text-ink-3">{about(t)}</span>
      </>
    ),
  },
  { id: "dates", header: "Dates", track: "minmax(0,1.3fr)", cell: (t) => <span className="tabular-nums text-ink-2">{dates(t)}</span> },
  { id: "target", header: "Target", track: "minmax(0,1fr)", cell: (t) => <span className="tabular-nums text-ink">{amountText(t.target, t.measure)}</span> },
  { id: "achieved", header: "Achieved", track: "minmax(0,1.4fr)", cell: (t) => <Achieved target={t} /> },
  { id: "incentive", header: "Incentive", track: "minmax(0,0.9fr)", cell: (t) => <span className="tabular-nums text-ink-2">{incentive(t)}</span> },
  { id: "state", header: "State", track: "100px", cell: (t) => <StateBadge target={t} /> },
];

function stacked(t: SalesTarget) {
  return (
    <>
      <span className="flex min-w-0 items-center gap-2">
        <span className="min-w-0 flex-1 truncate text-[13.5px] font-medium text-ink">{t.name}</span>
        <StateBadge target={t} />
      </span>
      <span className="text-[12px] text-ink-3">{about(t)}</span>
      <Achieved target={t} />
      <span className="flex flex-wrap gap-x-3 gap-y-1 text-[12px] tabular-nums text-ink-3">
        <span>Target {amountText(t.target, t.measure)}</span>
        <span>Incentive {incentive(t)}</span>
        <span>{dates(t)}</span>
      </span>
    </>
  );
}
