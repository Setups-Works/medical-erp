"use client";

import { isApiError, type PurchaseTile } from "@meno/api-client";
import { Button, Callout, Card, PageHeader, Skeleton } from "@meno/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { useOrders, usePurchaseDashboard } from "../queries";
import { usePendingOrderLines } from "../mergeQueries";
import { sortTiles, tileTitle, tileView } from "../utils";

const PERMISSION = "purchase.dashboard.view";

/**
 * Purchase dashboard (/purchase, PUR-12). Four headline tiles from GET /api/v1/dashboard/purchase. Open orders and pending lines are filled
 * from their lists; a tile with no figure is said plainly and never shown as 0.
 */
export function PurchaseDashboardScreen() {
  const permissions = usePermissions();
  const dashboard = usePurchaseDashboard();
  const issued = useOrders({ status: "ISSUED" }, 0);
  const pending = usePendingOrderLines({}, 0, 1);
  const denied = (!permissions.isPending && !permissions.isError && !permissions.has(PERMISSION)) || (dashboard.isError && isApiError(dashboard.error) && dashboard.error.status === 403);

  const header = <PageHeader eyebrow="Purchase" title="Purchase dashboard" description="Open orders, pending receipts, payables due and price changes at a glance." className="mb-0" />;

  if (denied) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to see the purchase dashboard. Ask the business owner if you need it.</Callout>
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
            <Button variant="outline" size="sm" onClick={() => void dashboard.refetch()} data-testid="purchase-retry">
              Try again
            </Button>
          }
        >
          Couldn&rsquo;t load the purchase dashboard.
        </Callout>
      </div>
    );
  }
  if (dashboard.isPending) {
    return (
      <div className="flex flex-col gap-4" aria-busy="true" aria-label="Loading" data-testid="purchase-loading">
        {header}
        <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
          {Array.from({ length: 4 }, (_, i) => (
            <Skeleton key={i} className="h-28" />
          ))}
        </div>
      </div>
    );
  }

  const tiles = sortTiles(dashboard.data.tiles ?? []).map((t) => liveTile(t, issued.data?.totalItems, pending.data?.totalItems));
  return (
    <div className="flex flex-col gap-6" data-testid="purchase-dashboard">
      {header}
      <ul className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4" data-testid="purchase-tiles">
        {tiles.map((tile) => (
          <li key={tile.key ?? tileTitle(tile.key)} className="min-w-0">
            <Tile tile={tile} />
          </li>
        ))}
      </ul>
    </div>
  );
}

/** Orders and pending lines come from their own lists; payables and price changes have no total yet, so they say where to look. */
function liveTile(tile: PurchaseTile, openOrders: number | undefined, pendingLines: number | undefined): PurchaseTile {
  if (tile.key === "OPEN_POS" && openOrders !== undefined) return { ...tile, status: "AVAILABLE", value: String(openOrders), reason: undefined };
  if (tile.key === "PENDING_GRNS" && pendingLines !== undefined) return { ...tile, status: "AVAILABLE", value: String(pendingLines), reason: undefined };
  if (tile.key === "PAYABLES_DUE") return { ...tile, reason: "There is no total across suppliers yet. Open a supplier to see what you owe them." };
  if (tile.key === "PRICE_CHANGES") return { ...tile, reason: "Open Price analysis to compare purchase rates." };
  return tile;
}

function Tile({ tile }: { tile: PurchaseTile }) {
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
