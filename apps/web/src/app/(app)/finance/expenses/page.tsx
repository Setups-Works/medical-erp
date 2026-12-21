import type { Metadata } from "next";
import { CashEntriesScreen } from "@/features/finance/components/CashEntriesScreen";

export const metadata: Metadata = { title: "Expenses" };

export default function Page() {
  return <CashEntriesScreen type="EXPENSE" />;
}
