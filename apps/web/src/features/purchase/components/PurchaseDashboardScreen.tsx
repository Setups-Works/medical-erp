"use client";

import Link from "next/link";
import { isApiError, type PurchaseTile } from "@marunthagam/api-client";
import { Button, Callout, Card, PageHeader, Skeleton } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { usePurchaseDashboard } from "../queries";
import { sortTiles, tileHref, tileTitle, tileUnit, tileView } from "../utils";

const PERMISSION = "purchase.dashboard.view";

/**
 * Purchase dashboard (/purchase, PUR-12). Four headline tiles from GET /api/v1/dashboard/purchase, each linked to the page
 * behind its figure. A tile the server can't work out says why and is never shown as 0. No number maths here.
 */
export function PurchaseDashboardScreen() {
  const permissions = usePermissions();
  const dashboard = usePurchaseDashboard();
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

  const tiles = sortTiles(dashboard.data.tiles ?? []);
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

function Tile({ tile }: { tile: PurchaseTile }) {
  const view = tileView(tile);
  const unit = view.kind === "value" ? tileUnit(tile.key, view.value) : undefined;
  const href = tileHref(tile.key);
  return (
    <Card className="flex h-full flex-col gap-2" data-testid={`tile-${tile.key ?? "unknown"}`}>
      <h2 className="text-[13px] font-medium text-ink-3">{tileTitle(tile.key)}</h2>
      {view.kind === "value" ? (
        <>
          <p className="break-words text-[24px] font-medium tabular-nums text-ink" data-testid="tile-value">
            {href ? <Link href={href} className="hover:underline">{view.value}</Link> : view.value}
          </p>
          {unit && <p className="text-[12.5px] text-ink-3">{unit}</p>}
        </>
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
