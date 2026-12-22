import type { Metadata } from "next";
import { EInvoicesScreen } from "@/features/eInvoices/components/EInvoicesScreen";

export const metadata: Metadata = { title: "E-invoices" };

export default function Page() {
  return <EInvoicesScreen />;
}
