import type { Metadata } from "next";
import { PrescriptionsScreen } from "@/features/hospital/components/PrescriptionsScreen";

export const metadata: Metadata = { title: "Received prescriptions" };

// PAGES.md /admin/integrations (INT-07, INT-08).
export default function Page() {
  return <PrescriptionsScreen />;
}
