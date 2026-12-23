import type { Metadata } from "next";
import { BranchDashboardScreen } from "@/features/dashboard/components/BranchDashboardScreen";

export const metadata: Metadata = { title: "Branch dashboard" };

export default function Page() {
  return <BranchDashboardScreen />;
}
