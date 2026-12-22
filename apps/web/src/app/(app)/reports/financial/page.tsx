import type { Metadata } from "next";
import { FinalAccountsScreen } from "@/features/finalAccounts/components/FinalAccountsScreen";

export const metadata: Metadata = { title: "Financial reports" };

// PAGES.md /reports/financial (ACX-07, RPT-07): final accounts and the outstanding reports.
export default function Page() {
  return <FinalAccountsScreen />;
}
