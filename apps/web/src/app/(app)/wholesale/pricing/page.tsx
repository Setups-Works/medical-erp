import type { Metadata } from "next";
import { DistributorPricingScreen } from "@/features/distributorPricing/components/DistributorPricingScreen";

export const metadata: Metadata = { title: "Distributor pricing" };

export default function Page() {
  return <DistributorPricingScreen />;
}
