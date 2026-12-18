import type { Metadata } from "next";
import { SecurityScreen } from "@/features/platform/components/SecurityScreen";

export const metadata: Metadata = { title: "Security assurance" };

export default function Page() {
  return <SecurityScreen />;
}
