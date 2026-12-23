import type { Metadata } from "next";
import { CentralControlScreen } from "@/features/centralControl/components/CentralControlScreen";

export const metadata: Metadata = { title: "Head-office control" };

// PAGES.md /admin/central-control (PLT-29): central masters and settings pushed to outlets, override rules, the push log.
export default function Page() {
  return <CentralControlScreen />;
}
