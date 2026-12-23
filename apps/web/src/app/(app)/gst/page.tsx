import type { Metadata } from "next";
import { GstSummaryScreen } from "@/features/gst/components/GstSummaryScreen";

export const metadata: Metadata = { title: "GST summary" };

export default function Page() {
  return <GstSummaryScreen />;
}
