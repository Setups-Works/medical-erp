import type { Metadata } from "next";
import { QuickBillScreen } from "@/features/quickBill/components/QuickBillScreen";

export const metadata: Metadata = { title: "Quick bill" };

export default function Page() {
  return <QuickBillScreen />;
}
