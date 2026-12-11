import type { Metadata } from "next";
import { PaymentSettingsScreen } from "@/features/settings/components/PaymentSettingsScreen";

export const metadata: Metadata = { title: "Payment settings" };

export default function Page() {
  return <PaymentSettingsScreen />;
}
