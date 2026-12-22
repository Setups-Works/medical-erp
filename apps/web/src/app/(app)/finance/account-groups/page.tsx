import type { Metadata } from "next";
import { LedgerGroupsScreen } from "@/features/finance/components/LedgerGroupsScreen";

export const metadata: Metadata = { title: "Ledger groups" };

// PAGES.md /finance/account-groups (ACX-14): the chart-of-accounts tree of groups and sub-groups.
export default function Page() {
  return <LedgerGroupsScreen />;
}
