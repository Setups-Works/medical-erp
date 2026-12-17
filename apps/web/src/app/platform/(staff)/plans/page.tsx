import type { Metadata } from "next";
import { PlansScreen } from "@/features/platform/components/PlansScreen";

export const metadata: Metadata = { title: "Plan catalogue" };

export default function Page() {
  return <PlansScreen />;
}
