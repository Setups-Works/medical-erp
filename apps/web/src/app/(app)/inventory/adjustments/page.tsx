import type { Metadata } from "next";
import { AdjustmentsScreen } from "@/features/inventory/components/AdjustmentsScreen";

export const metadata: Metadata = { title: "Stock adjustments" };

export default function Page() {
  return <AdjustmentsScreen />;
}
