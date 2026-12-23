import type { Metadata } from "next";
import { BankReconciliationScreen } from "@/features/financeRegisters/BankReconciliationScreen";

export const metadata: Metadata = { title: "Bank reconciliation" };

export default function Page() {
  return <BankReconciliationScreen />;
}
