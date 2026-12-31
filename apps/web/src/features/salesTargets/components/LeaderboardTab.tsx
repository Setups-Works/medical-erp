"use client";

import type { SalesTargetLeader } from "@marunthagam/api-client";
import { Button, Callout, DataTable, Progress, formatMoney, type TableColumn } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useTargetLeaderboard } from "../queries";

const COLUMNS: TableColumn<SalesTargetLeader>[] = [
  { key: "rank", header: "Rank", numeric: true, cell: (r) => r.rank },
  { key: "name", header: "Salesman", cell: (r) => <span className="font-medium text-ink">{r.name}</span> },
  { key: "reached", header: "Targets reached", numeric: true, cell: (r) => `${r.reached} of ${r.targets}` },
  {
    key: "average",
    header: "Average achieved",
    cell: (r) => (
      <span className="flex min-w-32 flex-col gap-1">
        <span className="tabular-nums">{r.averagePercent}%</span>
        <Progress value={Math.min(100, Number(r.averagePercent))} label={`${r.name}: average achieved`} />
      </span>
    ),
  },
  { key: "incentive", header: "Incentive so far", numeric: true, cell: (r) => <span className="font-medium text-ink">{formatMoney(r.incentive)}</span> },
];

/** Salesmen ranked by how much of their targets they reached, on average. */
export function LeaderboardTab({ from, to, enabled }: { from?: string; to?: string; enabled: boolean }) {
  const board = useTargetLeaderboard(from, to, enabled);
  if (board.isError)
    return (
      <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void board.refetch()}>Try again</Button>}>
        {problemMessage(board.error, "Couldn't load the leaderboard.")}
      </Callout>
    );
  return (
    <div className="flex flex-col gap-3">
      <DataTable label="Leaderboard" rows={enabled ? (board.data?.items ?? []) : []} getKey={(r) => r.salesmanId ?? ""} columns={COLUMNS} loading={enabled && board.isPending} emptyTitle="No salesman has a target in these dates." data-testid="target-leaderboard" />
      {(board.data?.items?.length ?? 0) > 0 && (
        <p className="text-[12.5px] text-ink-3">
          Incentives in all: <span className="font-medium text-ink" data-testid="target-incentive-total">{formatMoney(board.data?.incentiveTotal)}</span>. Each target counts over its own whole period, and the figure can change until the period ends.
        </p>
      )}
    </div>
  );
}
