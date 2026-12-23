import type { Metadata } from "next";
import { PeriodLockScreen } from "@/features/periodLock/components/PeriodLockScreen";

export const metadata: Metadata = { title: "Period lock" };

// PAGES.md /finance/period-lock (PLT-23): lock months against posting and back-dating.
export default function Page() {
  return <PeriodLockScreen />;
}
