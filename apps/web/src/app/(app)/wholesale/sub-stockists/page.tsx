import type { Metadata } from "next";
import { SubStockistsScreen } from "@/features/subStockists/components/SubStockistsScreen";

export const metadata: Metadata = { title: "Sub-stockists" };

export default function Page() {
  return <SubStockistsScreen />;
}
