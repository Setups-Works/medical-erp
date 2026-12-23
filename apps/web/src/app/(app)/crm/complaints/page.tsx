import type { Metadata } from "next";
import { ComplaintsScreen } from "@/features/crm/components/ComplaintsScreen";

export const metadata: Metadata = { title: "Complaints" };

export default function Page() {
  return <ComplaintsScreen />;
}
