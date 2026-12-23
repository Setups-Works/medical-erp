import type { Metadata } from "next";
import { LoansScreen } from "@/features/financeRegisters/LoansScreen";

export const metadata: Metadata = { title: "Loans" };

export default function Page() {
  return <LoansScreen />;
}
