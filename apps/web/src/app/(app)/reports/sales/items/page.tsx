import type { Metadata } from "next";
import { SalesItemsScreen } from "@/features/reports/components/SalesItemsScreen";

export const metadata: Metadata = { title: "Item-wise sales" };

export default function Page() {
  return <SalesItemsScreen />;
}
