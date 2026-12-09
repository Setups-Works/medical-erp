import type { Metadata } from "next";
import { ExpiredStockScreen } from "@/features/inventory/components/ExpiredStockScreen";

export const metadata: Metadata = { title: "Expired stock" };

export default function Page() {
  return <ExpiredStockScreen />;
}
