import type { Metadata } from "next";
import { OnlineOrdersScreen } from "@/features/onlineOrders/components/OnlineOrdersScreen";

export const metadata: Metadata = { title: "Online orders" };

export default function Page() {
  return <OnlineOrdersScreen />;
}
