import type { Metadata } from "next";
import { QuotationsScreen } from "@/features/quotations/components/QuotationsScreen";

export const metadata: Metadata = { title: "Quotations" };

export default function Page() {
  return <QuotationsScreen />;
}
