"use client";

import { useState } from "react";
import type { SubStockist } from "@marunthagam/api-client";
import { Button, PageHeader, Tabs, TabsContent, TabsList, TabsTrigger, formatDate } from "@marunthagam/ui";
import { ProfileDialog } from "./ProfileDialog";
import { SalesTab } from "./SalesTab";
import { SettlementsTab } from "./SettlementsTab";
import { ClaimsTab, StockTab, SuppliesTab } from "./ReadTabs";

type Props = { subStockist: SubStockist; canManage: boolean; onBack: () => void; onChanged: (s: SubStockist) => void };

/** One sub-stockist: what they hold, their sales, what was sent, their claims and the settlements. */
export function SubStockistDetail({ subStockist, canManage, onBack, onChanged }: Props) {
  const [tab, setTab] = useState("stock");
  const [editing, setEditing] = useState(false);
  const id = subStockist.id ?? "";
  return (
    <div className="flex flex-col gap-4">
      <PageHeader
        eyebrow="Sub-stockist"
        title={subStockist.name ?? ""}
        description={[subStockist.territory, `Since ${formatDate(subStockist.startDate)}`, subStockist.commissionPercent == null ? "No commission" : `Commission ${subStockist.commissionPercent}%`, subStockist.active ? null : "Inactive"]
          .filter(Boolean)
          .join(" · ")}
        actions={
          <div className="flex flex-wrap gap-2">
            <Button variant="outline" onClick={onBack} data-testid="substockist-back">
              All sub-stockists
            </Button>
            {canManage && (
              <Button variant="outline" onClick={() => setEditing(true)}>
                Change arrangement
              </Button>
            )}
          </div>
        }
      />
      <Tabs value={tab} onValueChange={setTab}>
        <TabsList aria-label={subStockist.name ?? "Sub-stockist"}>
          <TabsTrigger value="stock">Stock held</TabsTrigger>
          <TabsTrigger value="sales">Their sales</TabsTrigger>
          <TabsTrigger value="supplies">Sent</TabsTrigger>
          <TabsTrigger value="claims">Claims</TabsTrigger>
          <TabsTrigger value="settlements">Settlements</TabsTrigger>
        </TabsList>
        <div className="mt-4">
          <TabsContent value="stock">
            <StockTab id={id} />
          </TabsContent>
          <TabsContent value="sales">
            <SalesTab subStockist={subStockist} canManage={canManage} />
          </TabsContent>
          <TabsContent value="supplies">
            <SuppliesTab id={id} />
          </TabsContent>
          <TabsContent value="claims">
            <ClaimsTab id={id} />
          </TabsContent>
          <TabsContent value="settlements">
            <SettlementsTab subStockist={subStockist} canManage={canManage} />
          </TabsContent>
        </div>
      </Tabs>
      {editing && <ProfileDialog subStockist={subStockist} onClose={() => setEditing(false)} onSaved={onChanged} />}
    </div>
  );
}
