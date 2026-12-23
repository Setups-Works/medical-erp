import type { Metadata } from "next";
import { AccountingIntegrationsScreen } from "@/features/accounting/components/AccountingIntegrationsScreen";

export const metadata: Metadata = { title: "Accounting integrations" };

export default function Page() {
  return <AccountingIntegrationsScreen />;
}
