"use client";

import Link from "next/link";
import { isApiError, type InventoryTile } from "@marunthagam/api-client";
import { Button, Callout, Icon, PageHeader, Skeleton } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { useInventoryDashboard } from "../queries";
import { KpiGrid } from "@/features/dashboard/components/KpiGrid";
import { KpiTile } from "@/features/dashboard/components/KpiTile";
import { LowStockCard } from "@/features/dashboard/components/home/LowStockCard";
import { NearExpiryCard } from "@/features/dashboard/components/home/NearExpiryCard";
import { EXPIRY_PERMISSION, LOWSTOCK_VIEW, STOCK_PERMISSION, sortTiles, tileLowStockHref, tileStockHref, tileText, tileTitle, tileUnit, tileView } from "../utils";

const PERMISSION = "inventory.dashboard.view";

/**
 * Inventory dashboard (/dashboard/inventory, DSH-04). Six headline tiles from GET /api/v1/dashboard/inventory. Stock value
 * (money) and the Near expiry / Expired batch counts have values; a tile the server can't work out yet arrives "not
 * available" with its reason, said plainly and never shown as 0. Values are formatted from the strings the server sent
 * (no number maths). With inventory.stock.view those three tiles link to the Stock overview; Low stock (a count of medicines at or below their reorder level) links to the Low stock page with inventory.lowstock.view.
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
  const canViewStock = permissions.has(STOCK_PERMISSION);
  const canViewLowStock = permissions.has(LOWSTOCK_VIEW);
  const anyMissing = tiles.some((t) => tileView(t).kind === "unavailable");
  return (
    <div className="flex flex-col gap-4" data-testid="inventory-dashboard">
      {header}
      {anyMissing && <Callout tone="info">Some figures appear here once the stock they need is built. Each one says what it is waiting for.</Callout>}
      <div data-testid="inventory-tiles">
        <KpiGrid>
          {tiles.map((tile) => (
            <Tile key={tile.key ?? tileTitle(tile.key)} tile={tile} canViewStock={canViewStock} canViewLowStock={canViewLowStock} />
          ))}
        </KpiGrid>
      </div>
      <div className="grid gap-4 lg:grid-cols-2">
        {permissions.has(EXPIRY_PERMISSION) && <NearExpiryCard />}
        {canViewLowStock && <LowStockCard />}
      </div>
    </div>
  );
}

function Tile({ tile, canViewStock, canViewLowStock }: { tile: InventoryTile; canViewStock: boolean; canViewLowStock: boolean }) {
  const view = tileView(tile);
  const available = view.kind === "value";
  const lowHref = canViewLowStock && available ? tileLowStockHref(tile.key) : undefined;
  const href = lowHref ?? (canViewStock && available ? tileStockHref(tile.key) : undefined);
  const unit = view.kind === "value" ? tileUnit(tile.key, view.value) : undefined;
  return (
    <KpiTile
      id={tile.key ?? "unknown"}
      title={tileTitle(tile.key)}
      value={view.kind === "value" ? tileText(tile.key, view.value) : null}
      reason={view.kind === "value" ? undefined : view.reason}
      note={unit}
      footer={
        href && (
          <Link href={href} className="mt-auto inline-flex items-center gap-1 self-start pt-2 text-[12.5px] font-medium text-ink hover:underline" data-testid={`tile-link-${tile.key}`}>
            {lowHref ? "View low stock" : "View stock"}
            <Icon name="arrow-right" />
          </Link>
        )
      }
    />
  );
}
