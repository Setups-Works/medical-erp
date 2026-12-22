import type { Metadata } from "next";
import { StockRequestsScreen } from "@/features/stockRequests/components/StockRequestsScreen";

export const metadata: Metadata = { title: "Stock requests" };

// PAGES.md /crm/stock-requests (CRM-11): customers waiting for out-of-stock medicines.
export default function Page() {
  return <StockRequestsScreen />;
}
