import type { Metadata } from "next";
import { DeliveryTrackingScreen } from "@/features/delivery-challans/components/DeliveryTrackingScreen";

export const metadata: Metadata = { title: "Delivery tracking" };

// PAGES.md /wholesale/delivery (WHS-05): shipment status of the delivery challans.
export default function Page() {
  return <DeliveryTrackingScreen />;
}
