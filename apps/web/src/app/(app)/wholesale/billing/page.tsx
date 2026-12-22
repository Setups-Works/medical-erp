import type { Metadata } from "next";
import { NewSalesInvoiceScreen } from "@/features/sales/components/NewSalesInvoiceScreen";

export const metadata: Metadata = { title: "Bulk billing" };

// WHS-03: the sales invoice form opened as a wholesale invoice (same API, `saleType` WHOLESALE, A4).
export default function Page() {
  return <NewSalesInvoiceScreen wholesale />;
}
