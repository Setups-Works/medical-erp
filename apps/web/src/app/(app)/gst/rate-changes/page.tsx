import type { Metadata } from "next";
import { RateChangesScreen } from "@/features/gst/components/RateChangesScreen";

export const metadata: Metadata = { title: "GST rate changes" };

export default function Page() {
  return <RateChangesScreen />;
}
