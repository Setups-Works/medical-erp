import type { Metadata } from "next";
import { BatchSalesScreen } from "@/features/reports/components/BatchSalesScreen";

export const metadata: Metadata = { title: "Batch-wise sales" };

export default function Page() {
  return <BatchSalesScreen />;
}
