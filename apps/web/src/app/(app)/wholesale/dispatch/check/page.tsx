import type { Metadata } from "next";
import { DispatchCheckScreen } from "@/features/dispatch-check/components/DispatchCheckScreen";

export const metadata: Metadata = { title: "Dispatch checking" };

// PAGES.md /wholesale/dispatch/check (WHS-19): scan the items and batches of a packed challan before it leaves.
export default function Page() {
  return <DispatchCheckScreen />;
}
