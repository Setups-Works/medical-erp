import type { Metadata } from "next";
import { SecurityCentreScreen } from "@/features/securityCentre/components/SecurityCentreScreen";

export const metadata: Metadata = { title: "Security centre" };

// PAGES.md /admin/security-center (SEC-12, SEC-13): score, passkeys, sessions, devices, risky events and the policy.
export default function Page() {
  return <SecurityCentreScreen />;
}
