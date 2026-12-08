import type { Metadata } from "next";
import { SalesInvoicesScreen } from "@/features/sales/components/SalesInvoicesScreen";

export const metadata: Metadata = { title: "Sales invoices" };

export default function Page() {
  return <SalesInvoicesScreen />;
}
