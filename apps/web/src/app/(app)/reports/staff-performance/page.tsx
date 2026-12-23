import type { Metadata } from "next";
import { StaffPerformanceScreen } from "@/features/staffPerformance/components/StaffPerformanceScreen";

export const metadata: Metadata = { title: "Staff performance" };

// PAGES.md /reports/staff-performance (ANX-08): sales, bills, discounts and returns by user and salesman.
export default function Page() {
  return <StaffPerformanceScreen />;
}
