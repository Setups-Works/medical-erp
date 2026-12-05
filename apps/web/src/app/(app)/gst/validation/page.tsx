import type { Metadata } from "next";
import { InvoiceValidationScreen } from "@/features/gst/components/InvoiceValidationScreen";

export const metadata: Metadata = { title: "Invoice validation" };

export default function Page() {
  return <InvoiceValidationScreen />;
}
