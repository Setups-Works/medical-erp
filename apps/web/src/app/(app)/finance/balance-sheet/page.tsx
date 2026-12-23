import type { Metadata } from "next";
import { StatementScreen } from "@/features/finalAccounts/components/StatementScreen";

export const metadata: Metadata = { title: "Balance sheet" };

export default function Page() {
  return <StatementScreen kind="balance" />;
}
