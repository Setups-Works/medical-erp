import type { Metadata } from "next";
import { OwnerPhoneScreen } from "@/features/ownerPhone/components/OwnerPhoneScreen";

// The manifest is this page's own: "Add to Home screen" on the owner's phone opens here (ADR-0030).
export const metadata: Metadata = { title: "Owner overview", manifest: "/owner-manifest.json" };

export default function Page() {
  return <OwnerPhoneScreen />;
}
