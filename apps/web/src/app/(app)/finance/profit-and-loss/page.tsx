import type { Metadata } from "next";
import { StatementScreen } from "@/features/finalAccounts/components/StatementScreen";

export const metadata: Metadata = { title: "Profit & loss" };

export default function Page() {
  return <StatementScreen kind="pl" />;
}
