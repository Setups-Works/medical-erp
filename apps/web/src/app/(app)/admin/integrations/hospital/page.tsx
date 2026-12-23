import type { Metadata } from "next";
import { HospitalScreen } from "@/features/hospital/components/HospitalScreen";

export const metadata: Metadata = { title: "Hospital pharmacy" };

// PAGES.md /admin/integrations (INT-09, INT-13, INT-14).
export default function Page() {
  return <HospitalScreen />;
}
