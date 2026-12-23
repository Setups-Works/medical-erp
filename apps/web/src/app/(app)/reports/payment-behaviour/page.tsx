import type { Metadata } from "next";
import { PaymentBehaviourScreen } from "@/features/reports/components/PaymentBehaviourScreen";

export const metadata: Metadata = { title: "Payment behaviour" };

export default function Page() {
  return <PaymentBehaviourScreen />;
}
