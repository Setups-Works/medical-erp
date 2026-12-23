import type { Metadata } from "next";
import { OnboardingPipelineScreen } from "@/features/platform/components/OnboardingPipelineScreen";

export const metadata: Metadata = { title: "Onboarding pipeline" };

export default function Page() {
  return <OnboardingPipelineScreen />;
}
