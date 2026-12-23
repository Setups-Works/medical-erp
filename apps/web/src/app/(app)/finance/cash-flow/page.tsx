import type { Metadata } from "next";
import { CashFlowStatementScreen } from "@/features/finalAccounts/components/CashFlowStatementScreen";

export const metadata: Metadata = { title: "Cash flow" };

export default function Page() {
  return <CashFlowStatementScreen />;
}
