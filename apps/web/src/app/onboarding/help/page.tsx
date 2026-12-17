import type { Metadata } from "next";
import { SetUpHelp } from "@/features/onboarding/components/SetUpHelp";

export const metadata: Metadata = { title: "Set-up help" };

export default function Page() {
  return <SetUpHelp />;
}
