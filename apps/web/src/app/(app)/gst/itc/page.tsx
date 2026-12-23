import type { Metadata } from "next";
import { ItcScreen } from "@/features/gst/components/ItcScreen";

export const metadata: Metadata = { title: "Input tax credit" };

export default function Page() {
  return <ItcScreen />;
}
