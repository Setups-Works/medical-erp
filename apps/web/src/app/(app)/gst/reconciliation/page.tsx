import type { Metadata } from "next";
import { GstReconciliationScreen } from "@/features/gst/components/GstReconciliationScreen";

export const metadata: Metadata = { title: "GST reconciliation" };

export default function Page() {
  return <GstReconciliationScreen />;
}
