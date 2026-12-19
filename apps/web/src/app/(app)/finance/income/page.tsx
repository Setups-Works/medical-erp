import type { Metadata } from "next";
import { CashEntriesScreen } from "@/features/finance/components/CashEntriesScreen";

export const metadata: Metadata = { title: "Income" };

export default function Page() {
  return <CashEntriesScreen type="INCOME" />;
}
