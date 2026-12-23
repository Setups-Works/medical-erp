import type { Metadata } from "next";
import { OwnerDigestScreen } from "@/features/ownerDigest/components/OwnerDigestScreen";

export const metadata: Metadata = { title: "Owner digest" };

// PAGES.md /admin/notifications/digest (NTF-07): the end-of-day summary by email and WhatsApp.
export default function Page() {
  return <OwnerDigestScreen />;
}
