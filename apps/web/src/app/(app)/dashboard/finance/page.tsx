import type { Metadata } from "next";
import { FinanceDashboardScreen } from "@/features/dashboard/components/FinanceDashboardScreen";

export const metadata: Metadata = { title: "Financial dashboard" };

export default function Page() {
  return <FinanceDashboardScreen />;
}
