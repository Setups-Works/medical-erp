import type { Metadata } from "next";
import { RetailDashboardScreen } from "@/features/sales/components/RetailDashboardScreen";

export const metadata: Metadata = { title: "Retail dashboard" };

export default function Page() {
  return <RetailDashboardScreen />;
}
