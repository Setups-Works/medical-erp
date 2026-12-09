import type { Metadata } from "next";
import { HsnSummaryScreen } from "@/features/gst/components/HsnSummaryScreen";

export const metadata: Metadata = { title: "HSN summary" };

export default function Page() {
  return <HsnSummaryScreen />;
}
