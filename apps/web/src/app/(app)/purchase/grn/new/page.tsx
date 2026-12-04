import type { Metadata } from "next";
import { NewGoodsReceiptScreen } from "@/features/purchase/components/NewGoodsReceiptScreen";

export const metadata: Metadata = { title: "New goods received note" };

// A sub-page of Goods received (/purchase/grn): the line grid is too wide for a drawer, so it has its own route.
export default function Page() {
  return <NewGoodsReceiptScreen />;
}
