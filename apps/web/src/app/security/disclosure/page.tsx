import type { Metadata } from "next";
import { DisclosureScreen } from "@/features/disclosure/components/DisclosureScreen";

export const metadata: Metadata = { title: "Report a security problem" };

export default function Page() {
  return <DisclosureScreen />;
}
