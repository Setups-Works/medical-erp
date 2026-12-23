import type { Metadata } from "next";
import { Gstr9Screen } from "@/features/gst/components/Gstr9Screen";

export const metadata: Metadata = { title: "GSTR-9 summary" };

export default function Page() {
  return <Gstr9Screen />;
}
