import type { Metadata } from "next";
import { CrmDashboardScreen } from "@/features/crm/components/CrmDashboardScreen";

export const metadata: Metadata = { title: "CRM dashboard" };

export default function Page() {
  return <CrmDashboardScreen />;
}
