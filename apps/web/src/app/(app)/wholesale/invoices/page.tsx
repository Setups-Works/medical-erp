import type { Metadata } from "next";
import { SalesInvoicesScreen } from "@/features/sales/components/SalesInvoicesScreen";

export const metadata: Metadata = { title: "Wholesale invoices" };

// WHS-03: the sales invoice list with wholesale invoices only; each opens its wholesale page (/wholesale/invoices/detail?id=).
export default function Page() {
  return <SalesInvoicesScreen wholesale />;
}
