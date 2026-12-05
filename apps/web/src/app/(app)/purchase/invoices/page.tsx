import type { Metadata } from "next";
import { PurchaseInvoicesScreen } from "@/features/purchase/components/PurchaseInvoicesScreen";

export const metadata: Metadata = { title: "Purchase invoices" };

export default function Page() {
  return <PurchaseInvoicesScreen />;
}
