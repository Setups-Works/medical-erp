import type { Metadata } from "next";
import { HelpScreen } from "@/features/support/components/HelpScreen";

export const metadata: Metadata = { title: "Help & support" };

export default function Page() {
  return <HelpScreen />;
}
