import type { Metadata } from "next";
import { StockVouchersScreen } from "@/features/vouchers/components/StockVouchersScreen";

export const metadata: Metadata = { title: "Stock vouchers" };

export default function Page() {
  return <StockVouchersScreen />;
}
