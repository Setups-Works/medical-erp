import type { Metadata } from "next";
import { GstSettingsScreen } from "@/features/gst/components/GstSettingsScreen";

export const metadata: Metadata = { title: "GST configuration" };

export default function Page() {
  return <GstSettingsScreen />;
}
