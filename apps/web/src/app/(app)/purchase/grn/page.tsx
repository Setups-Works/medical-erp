import type { Metadata } from "next";
import { GoodsReceivedScreen } from "@/features/purchase/components/GoodsReceivedScreen";

export const metadata: Metadata = { title: "Goods received" };

export default function Page() {
  return <GoodsReceivedScreen />;
}
