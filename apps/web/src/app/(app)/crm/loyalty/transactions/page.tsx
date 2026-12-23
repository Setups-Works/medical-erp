import type { Metadata } from "next";
import { LoyaltyTransactionsScreen } from "@/features/crm/components/LoyaltyTransactionsScreen";

export const metadata: Metadata = { title: "Loyalty transactions" };

export default function Page() {
  return <LoyaltyTransactionsScreen />;
}
