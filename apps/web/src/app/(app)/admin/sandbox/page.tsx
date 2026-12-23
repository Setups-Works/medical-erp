import type { Metadata } from "next";
import { SandboxScreen } from "@/features/sandbox/components/SandboxScreen";

export const metadata: Metadata = { title: "Sandbox" };

export default function Page() {
  return <SandboxScreen />;
}
