import type { Metadata } from "next";
import { PriceListsScreen } from "@/features/pricing/components/PriceListsScreen";

export const metadata: Metadata = { title: "Price lists" };

export default function Page() {
  return <PriceListsScreen />;
}
