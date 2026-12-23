import type { Metadata } from "next";
import { LoyaltyScreen } from "@/features/crm/components/LoyaltyScreen";

export const metadata: Metadata = { title: "Loyalty programme" };

export default function Page() {
  return <LoyaltyScreen />;
}
