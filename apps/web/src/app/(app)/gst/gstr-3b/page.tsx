import type { Metadata } from "next";
import { Gstr3bScreen } from "@/features/gst/components/Gstr3bScreen";

export const metadata: Metadata = { title: "GSTR-3B" };

export default function Page() {
  return <Gstr3bScreen />;
}
