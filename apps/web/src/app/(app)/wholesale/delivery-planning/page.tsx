import type { Metadata } from "next";
import { DeliveryPlanningScreen } from "@/features/wholesalePlanning/DeliveryPlanningScreen";

export const metadata: Metadata = { title: "Delivery planning" };

export default function Page() {
  return <DeliveryPlanningScreen />;
}
