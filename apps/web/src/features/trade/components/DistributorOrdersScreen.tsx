"use client";

import { useState } from "react";
import { Button, Callout, PageHeader, Tabs, TabsContent, TabsList, TabsTrigger } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useTradeConnections } from "../queries";
import { DistributorsTab } from "./DistributorsTab";
import { NewDistributorOrder } from "./NewDistributorOrder";
import { OrdersTab } from "./OrdersTab";
import { RetailersTab } from "./RetailersTab";

/**
 * /wholesale/distributor-orders (MKT-03). As a retailer: order from distributors on Marunthagam at their live rate, schemes and
 * stock. As a distributor: invite customers; their orders arrive under Retailer orders. Needs purchase.order.view;
 * ordering needs purchase.order.manage, links need trade.connection.manage. The API checks every call.
 */
export function DistributorOrdersScreen() {
  const permissions = usePermissions();
  const canView = permissions.has("purchase.order.view");
  const canOrder = permissions.has("purchase.order.manage");
  const canLink = permissions.has("trade.connection.manage");
  const connections = useTradeConnections(canView);
  const [tab, setTab] = useState("orders");
  const [ordering, setOrdering] = useState(false);
  const [openId, setOpenId] = useState<string | null>(null);
  const active = (connections.data?.distributors ?? []).filter((d) => d.status === "ACTIVE");

  if (!permissions.isPending && !permissions.isError && !canView)
    return (
      <div className="flex flex-col gap-4" data-testid="trade-denied">
        <PageHeader eyebrow="Wholesale" title="Distributor orders" />
        <Callout tone="warning">You don&rsquo;t have permission to see orders to distributors. Ask the business owner if you need it.</Callout>
      </div>
    );

  return (
    <div className="flex flex-col gap-4">
      <PageHeader
        eyebrow="Wholesale"
        title={ordering ? "New distributor order" : "Distributor orders"}
        description={ordering ? "Rates, schemes and stock come live from the distributor." : "Order from distributors who use Marunthagam, at their live rates and stock."}
        actions={
          ordering ? (
            <Button variant="outline" onClick={() => setOrdering(false)}>
              Back to orders
            </Button>
          ) : canOrder && active.length > 0 ? (
            <Button onClick={() => setOrdering(true)} data-testid="trade-new">
              New order
            </Button>
          ) : undefined
        }
      />
      {connections.isError && (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void connections.refetch()}>
              Try again
            </Button>
          }
        >
          {problemMessage(connections.error, "Couldn't load your links.")}
        </Callout>
      )}
      {ordering ? (
        <NewDistributorOrder
          distributors={active}
          onPlaced={(id) => {
            setOrdering(false);
            setTab("orders");
            setOpenId(id);
          }}
        />
      ) : (
        <Tabs value={tab} onValueChange={setTab}>
          <TabsList aria-label="Online ordering">
            <TabsTrigger value="orders">Orders</TabsTrigger>
            <TabsTrigger value="distributors">Distributors</TabsTrigger>
            {canLink && <TabsTrigger value="retailers">Retailers</TabsTrigger>}
          </TabsList>
          <TabsContent value="orders">
            <OrdersTab enabled={canView} canOrder={canOrder} openId={openId} onOpen={setOpenId} hasDistributor={active.length > 0} onShowDistributors={() => setTab("distributors")} />
          </TabsContent>
          <TabsContent value="distributors">
            <DistributorsTab rows={connections.data?.distributors ?? []} loading={connections.isPending} canLink={canLink} />
          </TabsContent>
          {canLink && (
            <TabsContent value="retailers">
              <RetailersTab connections={connections.data} loading={connections.isPending} />
            </TabsContent>
          )}
        </Tabs>
      )}
    </div>
  );
}
