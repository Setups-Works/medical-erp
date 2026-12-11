import type { Metadata } from "next";
import { AuditLogsScreen } from "@/features/admin/components/AuditLogsScreen";

export const metadata: Metadata = { title: "Audit logs" };

export default function Page() {
  return <AuditLogsScreen />;
}
