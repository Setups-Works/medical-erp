"use client";

import { useSearchParams } from "next/navigation";
import { Suspense } from "react";
import { EditPurchaseOrderScreen } from "@/features/purchase/components/NewPurchaseOrderPosScreen";
import { TabPage } from "@/features/workTabs/components/TabPage";

// Change a draft order (PUT /purchase-orders/{id}); the id is in the query because the static export can't pre-render it (ADR-0003).
function Edit() {
  return <EditPurchaseOrderScreen id={useSearchParams().get("id") ?? ""} />;
}

export default function Page() {
  return (
    <TabPage>
      <Suspense>
        <Edit />
      </Suspense>
    </TabPage>
  );
}
