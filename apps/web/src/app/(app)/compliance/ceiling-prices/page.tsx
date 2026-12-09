import type { Metadata } from "next";
import { CeilingPricesScreen } from "@/features/compliance/components/CeilingPricesScreen";

export const metadata: Metadata = { title: "Ceiling prices" };

export default function Page() {
  return <CeilingPricesScreen />;
}
