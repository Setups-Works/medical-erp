import type { Metadata } from "next";
import { ReliabilityScreen } from "@/features/platform/components/ReliabilityScreen";

export const metadata: Metadata = { title: "Reliability" };

// PAGES.md /platform/reliability (PLT-41, PLT-43, SEC-15): recovery, backups and their copies, restore drills, performance budgets.
export default function Page() {
  return <ReliabilityScreen />;
}
