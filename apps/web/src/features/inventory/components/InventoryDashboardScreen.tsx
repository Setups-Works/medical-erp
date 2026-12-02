"use client";

import { isApiError, type InventoryTile } from "@meno/api-client";
import { Button, Callout, Card, PageHeader, Skeleton } from "@meno/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { useInventoryDashboard } from "../queries";
import { sortTiles, tileTitle, tileView } from "../utils";

const PERMISSION = "inventory.dashboard.view";

/**
 * Inventory dashboard (/dashboard/inventory, DSH-04). Six headline tiles from GET /api/v1/dashboard/inventory. There are no
 * batch, stock ledger or GRN tables yet, so every tile arrives "not available" with the server's reason: it is said plainly
 * and nothing is shown as 0. A real value, when one arrives, is printed exactly as the server sent it (no number maths).
 */
export function InventoryDashboardScreen() {
  const permissions = usePermissions();
  const dashboard = useInventoryDashboard();
  const denied = (!permissions.isPending && !permissions.isError && !permissions.has(PERMISSION)) || (dashboard.isError && isApiError(dashboard.error) && dashboard.error.status === 403);

  const header = <PageHeader eyebrow="Dashboard" title="Inventory dashboard" description="Stock value, low stock, expiry and pending receipts at a glance." className="mb-0" />;

  if (denied) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to see the inventory dashboard. Ask the business owner if you need it.</Callout>
      </div>
    );
  }
  if (dashboard.isError) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void dashboard.refetch()} data-testid="inventory-retry">
              Try again
            </Button>
          }
        >
          Couldn&rsquo;t load the inventory dashboard.
        </Callout>
      </div>
    );
  }
  if (dashboard.isPending) {
    return (
      <div className="flex flex-col gap-4" aria-busy="true" aria-label="Loading" data-testid="inventory-loading">
        {header}
        <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
          {Array.from({ length: 6 }, (_, i) => (
            <Skeleton key={i} className="h-28" />
          ))}
        </div>
      </div>
    );
  }

  const tiles = sortTiles(dashboard.data.tiles ?? []);
  return (
    <div className="flex flex-col gap-6" data-testid="inventory-dashboard">
      {header}
      <Callout tone="info">Figures appear here once batches, the stock ledger and goods received notes (GRNs) are built.</Callout>
      <ul className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3" data-testid="inventory-tiles">
        {tiles.map((tile) => (
          <li key={tile.key ?? tileTitle(tile.key)} className="min-w-0">
            <Tile tile={tile} />
          </li>
        ))}
      </ul>
    </div>
  );
}

function Tile({ tile }: { tile: InventoryTile }) {
  const view = tileView(tile);
  return (
    <Card className="flex h-full flex-col gap-2" data-testid={`tile-${tile.key ?? "unknown"}`}>
      <h2 className="text-[13px] font-medium text-ink-3">{tileTitle(tile.key)}</h2>
      {view.kind === "value" ? (
        <p className="break-words text-[24px] font-medium tabular-nums text-ink" data-testid="tile-value">
          {view.value}
        </p>
      ) : (
        <>
          <p className="text-[15px] text-ink-3" data-testid="tile-unavailable">
            Not available yet
          </p>
          {view.reason && <p className="text-[12.5px] text-ink-3" data-testid="tile-reason">{view.reason}</p>}
        </>
      )}
    </Card>
  );
}
