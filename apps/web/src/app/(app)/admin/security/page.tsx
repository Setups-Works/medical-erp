import type { Metadata } from "next";
import { SecurityPolicyScreen } from "@/features/securityPolicy/components/SecurityPolicyScreen";

export const metadata: Metadata = { title: "Security policies" };

// PAGES.md /admin/security (PLT-35, PLT-36): the business's security policies and how sensitive fields are protected.
export default function Page() {
  return <SecurityPolicyScreen />;
}
