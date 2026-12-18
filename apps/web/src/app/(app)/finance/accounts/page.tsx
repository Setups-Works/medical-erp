import type { Metadata } from "next";
import { ChartOfAccountsScreen } from "@/features/finance/components/ChartOfAccountsScreen";

export const metadata: Metadata = { title: "Chart of accounts" };

export default function Page() {
  return <ChartOfAccountsScreen />;
}
