import type { Metadata } from "next";
import { IncomeTaxScreen } from "@/features/incomeTax/components/IncomeTaxScreen";

export const metadata: Metadata = { title: "Income-tax overview" };

export default function Page() {
  return <IncomeTaxScreen />;
}
