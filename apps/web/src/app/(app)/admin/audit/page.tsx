import type { Metadata } from "next";
import { AuditScreen } from "@/features/reports/components/AuditScreen";

export const metadata: Metadata = { title: "Audit logs" };

export default function Page() {
  return <AuditScreen eyebrow="Administration" title="Audit logs" />;
}
