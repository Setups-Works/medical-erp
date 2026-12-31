"use client";

import { useState } from "react";
import { Callout, PageHeader, Skeleton, Tabs, TabsContent, TabsList, TabsTrigger } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { MarketplaceCompare } from "./MarketplaceCompare";
import { PriceListsTab } from "./PriceListsTab";

/**
 * /purchase/marketplace (PUR-18): who sells a medicine at what rate, scheme and stock, across distributors on Marunthagam (live)
 * and the others (their price list or agreed rate), and one basket that becomes a purchase order for each. Needs
 * purchase.order.manage; price lists need purchase.offer.manage. The API checks every call.
 */
export function MarketplaceScreen() {
  const permissions = usePermissions();
  const [tab, setTab] = useState("compare");
  const canOrder = permissions.isError || permissions.has("purchase.order.manage");
  const canLoad = permissions.has("purchase.offer.manage");
  const header = <PageHeader eyebrow="Purchase" title="Distributor marketplace" description="Compare rates, schemes and stock, then order from several distributors at once." />;

  if (permissions.isPending)
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Skeleton className="h-40" />
      </div>
    );
  if (!canOrder)
    return (
      <div className="flex flex-col gap-4" data-testid="market-denied">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to order from distributors. Ask the business owner if you need it.</Callout>
      </div>
    );
  return (
    <div className="flex flex-col gap-4" data-testid="marketplace">
      {header}
      {canLoad ? (
        <Tabs value={tab} onValueChange={setTab}>
          <TabsList aria-label="Distributor marketplace">
            <TabsTrigger value="compare">Compare and order</TabsTrigger>
            <TabsTrigger value="lists">Price lists</TabsTrigger>
          </TabsList>
          {/* Kept mounted, so looking at the price lists doesn't empty the basket. */}
          <TabsContent value="compare" forceMount className="data-[state=inactive]:hidden">
            <MarketplaceCompare />
          </TabsContent>
          <TabsContent value="lists">
            <PriceListsTab />
          </TabsContent>
        </Tabs>
      ) : (
        <MarketplaceCompare />
      )}
    </div>
  );
}
