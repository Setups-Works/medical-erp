import type { Metadata } from "next";
import { DiscountReportScreen } from "@/features/reports/components/DiscountReportScreen";

export const metadata: Metadata = { title: "Discount report" };

export default function Page() {
  return <DiscountReportScreen />;
}
