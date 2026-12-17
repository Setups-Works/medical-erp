import type { Metadata } from "next";
import { RestrictedAlertsScreen } from "@/features/compliance/components/RestrictedAlertsScreen";

export const metadata: Metadata = { title: "Restricted medicine alerts" };

export default function Page() {
  return <RestrictedAlertsScreen />;
}
