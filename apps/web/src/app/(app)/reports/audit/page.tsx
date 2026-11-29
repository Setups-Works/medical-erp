import type { Metadata } from "next";
import { AuditScreen } from "@/features/reports/components/AuditScreen";

export const metadata: Metadata = { title: "Audit report" };

export default function Page() {
  return <AuditScreen />;
}
