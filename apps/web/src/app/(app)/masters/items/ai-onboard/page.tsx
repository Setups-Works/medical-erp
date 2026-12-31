import type { Metadata } from "next";
import { AiOnboardScreen } from "@/features/purchase/components/AiOnboardScreen";

export const metadata: Metadata = { title: "Add medicines from a bill" };

export default function Page() {
  return <AiOnboardScreen />;
}
