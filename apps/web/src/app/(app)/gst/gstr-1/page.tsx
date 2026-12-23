import type { Metadata } from "next";
import { Gstr1Screen } from "@/features/gst/components/Gstr1Screen";

export const metadata: Metadata = { title: "GSTR-1" };

export default function Page() {
  return <Gstr1Screen />;
}
