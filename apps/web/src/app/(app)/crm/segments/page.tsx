import type { Metadata } from "next";
import { SegmentsScreen } from "@/features/crm/components/SegmentsScreen";

export const metadata: Metadata = { title: "Customer segments" };

export default function Page() {
  return <SegmentsScreen />;
}
