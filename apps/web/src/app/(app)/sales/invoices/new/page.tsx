import type { Metadata } from "next";
import { NewSalesInvoiceScreen } from "@/features/sales/components/NewSalesInvoiceScreen";

export const metadata: Metadata = { title: "New sales invoice" };

export default function Page() {
  return <NewSalesInvoiceScreen />;
}
