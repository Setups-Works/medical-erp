import type { Metadata } from "next";
import { DamageManagementScreen } from "@/features/inventory/components/DamageManagementScreen";

export const metadata: Metadata = { title: "Damage management" };

export default function Page() {
  return <DamageManagementScreen />;
}
