import type { Metadata } from "next";
import { DeliveryScreen } from "@/features/delivery/components/DeliveryScreen";

export const metadata: Metadata = { title: "Home delivery" };

export default function Page() {
  return <DeliveryScreen />;
}
