import type { Metadata } from "next";
import { TrialBalanceScreen } from "@/features/finance/components/TrialBalanceScreen";

export const metadata: Metadata = { title: "Trial balance" };

export default function Page() {
  return <TrialBalanceScreen />;
}
