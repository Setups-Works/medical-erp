import type { Metadata } from "next";
import { ExpiryReportScreen } from "@/features/inventory/components/ExpiryReportScreen";

export const metadata: Metadata = { title: "Expiry report" };

export default function Page() {
  return <ExpiryReportScreen />;
}
