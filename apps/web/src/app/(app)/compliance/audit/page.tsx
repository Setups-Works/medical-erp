import type { Metadata } from "next";
import { RegulatoryAuditScreen } from "@/features/compliance/components/RegulatoryAuditScreen";

export const metadata: Metadata = { title: "Regulatory audit" };

export default function Page() {
  return <RegulatoryAuditScreen />;
}
