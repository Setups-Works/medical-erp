"use client";

import { useSearchParams } from "next/navigation";
import { Suspense } from "react";
import { EditPurchaseOrderScreen } from "@/features/purchase/components/NewPurchaseOrderPosScreen";

// Change a draft order (PUT /purchase-orders/{id}); the id is in the query because the static export can't pre-render it (ADR-0003).
function Edit() {
  return <EditPurchaseOrderScreen id={useSearchParams().get("id") ?? ""} />;
}

export default function Page() {
  return (
    <Suspense>
      <Edit />
    </Suspense>
  );
}
