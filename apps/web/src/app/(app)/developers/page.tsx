import type { Metadata } from "next";
import { DeveloperPortalScreen } from "@/features/developer/components/DeveloperPortalScreen";

export const metadata: Metadata = { title: "Developer portal" };

// PAGES.md /developers (INT-16, ADM-12): first steps, every call a key can make, webhook messages and the practice copy.
export default function Page() {
  return <DeveloperPortalScreen />;
}
