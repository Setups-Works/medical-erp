"use client";

import { useSearchParams } from "next/navigation";
import { NewSalesOrderScreen } from "./NewSalesOrderScreen";

/** The order form on the draft named by ?id=. */
export function EditSalesOrderRoute() {
  return <NewSalesOrderScreen orderId={useSearchParams().get("id") ?? ""} />;
}
