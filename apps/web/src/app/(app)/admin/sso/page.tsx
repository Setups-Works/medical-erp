import type { Metadata } from "next";
import { SsoScreen } from "@/features/sso/components/SsoScreen";

export const metadata: Metadata = { title: "Single sign-on" };

// PAGES.md /admin/sso (PLT-33, PLT-34): identity provider set-up and directory provisioning.
export default function Page() {
  return <SsoScreen />;
}
