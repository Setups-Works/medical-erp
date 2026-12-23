import type { Metadata } from "next";
import { RcmScreen } from "@/features/gst/components/RcmScreen";

export const metadata: Metadata = { title: "Reverse charge" };

export default function Page() {
  return <RcmScreen />;
}
