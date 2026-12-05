import type { Metadata } from "next";
import { NewAdjustmentScreen } from "@/features/inventory/components/NewAdjustmentScreen";

export const metadata: Metadata = { title: "New stock adjustment" };

export default function Page() {
  return <NewAdjustmentScreen />;
}
