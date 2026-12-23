import type { Metadata } from "next";
import { PlanStep } from "@/features/onboarding/components/PlanStep";

export const metadata: Metadata = { title: "Plan" };

export default function Page() {
  return <PlanStep />;
}
