import type { Metadata } from "next";
import { NewQuotationScreen } from "@/features/quotations/components/NewQuotationScreen";

export const metadata: Metadata = { title: "New quotation" };

// A sub-page of Quotations (PAGES.md /sales/quotations), reached from its "New quotation" button.
export default function Page() {
  return <NewQuotationScreen />;
}
