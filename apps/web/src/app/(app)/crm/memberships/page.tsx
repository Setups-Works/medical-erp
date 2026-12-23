import type { Metadata } from "next";
import { MembershipsScreen } from "@/features/crm/components/MembershipsScreen";

export const metadata: Metadata = { title: "Memberships" };

export default function Page() {
  return <MembershipsScreen />;
}
