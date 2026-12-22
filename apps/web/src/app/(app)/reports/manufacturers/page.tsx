import type { Metadata } from "next";
import { ManufacturerReportScreen } from "@/features/manufacturerReport/components/ManufacturerReportScreen";

export const metadata: Metadata = { title: "Manufacturer-wise reports" };

// PAGES.md /reports/manufacturers (RPT-20): sales, stock, expiry and returns by company.
export default function Page() {
  return <ManufacturerReportScreen />;
}
