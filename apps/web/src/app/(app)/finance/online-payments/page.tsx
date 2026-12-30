import type { Metadata } from "next";
import { OnlinePaymentsScreen } from "@/features/onlinePayments/components/OnlinePaymentsScreen";

export const metadata: Metadata = { title: "Online payments" };

// PAGES.md /finance/online-payments (POS-08): payments taken through Razorpay, the bill each is on, and refunds.
export default function Page() {
  return <OnlinePaymentsScreen />;
}
