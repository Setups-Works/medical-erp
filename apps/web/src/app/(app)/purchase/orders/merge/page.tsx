import type { Metadata } from "next";
import { MergeOrdersScreen } from "@/features/purchase/components/MergeOrdersScreen";

export const metadata: Metadata = { title: "Merge purchase orders" };

// A sub-page of Purchase orders (no sidebar row), opened from its header.
export default function Page() {
  return <MergeOrdersScreen />;
}
