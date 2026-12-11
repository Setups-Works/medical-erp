import type { Metadata } from "next";
import { WholesaleDashboardScreen } from "@/features/sales/components/WholesaleDashboardScreen";

export const metadata: Metadata = { title: "Wholesale dashboard" };

export default function Page() {
  return <WholesaleDashboardScreen />;
}
