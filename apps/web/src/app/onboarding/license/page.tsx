import type { Metadata } from "next";
import { LicenseStep } from "@/features/onboarding/components/LicenseStep";

export const metadata: Metadata = { title: "License" };

export default function Page() {
  return <LicenseStep />;
}
