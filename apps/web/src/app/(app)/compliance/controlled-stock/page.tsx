import type { Metadata } from "next";
import { ControlledStockScreen } from "@/features/compliance/components/ControlledStockScreen";

export const metadata: Metadata = { title: "Controlled stock register" };

export default function Page() {
  return <ControlledStockScreen />;
}
