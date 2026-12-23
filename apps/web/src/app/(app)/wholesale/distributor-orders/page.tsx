import type { Metadata } from "next";
import { DistributorOrdersScreen } from "@/features/trade/components/DistributorOrdersScreen";

export const metadata: Metadata = { title: "Distributor orders" };

export default function Page() {
  return <DistributorOrdersScreen />;
}
