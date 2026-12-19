import type { Metadata } from "next";
import { TradeSchemesScreen } from "@/features/pricing/components/TradeSchemesScreen";

export const metadata: Metadata = { title: "Trade schemes" };

export default function Page() {
  return <TradeSchemesScreen />;
}
