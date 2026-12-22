import type { Metadata } from "next";
import { EwayBillsScreen } from "@/features/ewayBills/components/EwayBillsScreen";

export const metadata: Metadata = { title: "E-way bills" };

export default function Page() {
  return <EwayBillsScreen />;
}
