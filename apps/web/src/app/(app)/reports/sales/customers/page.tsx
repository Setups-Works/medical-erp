import type { Metadata } from "next";
import { CustomerSalesScreen } from "@/features/customerSales/components/CustomerSalesScreen";

export const metadata: Metadata = { title: "Customer-wise sales" };

// PAGES.md /reports/sales/customers (RPT-02, ANX-03): customer performance.
export default function Page() {
  return <CustomerSalesScreen />;
}
