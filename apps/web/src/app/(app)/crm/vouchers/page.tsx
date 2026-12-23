import type { Metadata } from "next";
import { VouchersScreen } from "@/features/giftVouchers/components/VouchersScreen";

export const metadata: Metadata = { title: "Gift vouchers" };

export default function Page() {
  return <VouchersScreen />;
}
