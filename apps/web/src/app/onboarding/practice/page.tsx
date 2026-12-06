import type { Metadata } from "next";
import { PracticeStep } from "@/features/onboarding/components/PracticeStep";

export const metadata: Metadata = { title: "Practice" };

export default function Page() {
  return <PracticeStep />;
}
