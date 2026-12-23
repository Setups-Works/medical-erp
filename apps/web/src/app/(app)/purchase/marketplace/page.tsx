import type { Metadata } from "next";
import { MarketplaceScreen } from "@/features/trade/components/MarketplaceScreen";

export const metadata: Metadata = { title: "Distributor marketplace" };

export default function Page() {
  return <MarketplaceScreen />;
}
