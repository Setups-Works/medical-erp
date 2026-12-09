import type { Metadata } from "next";
import { DevicesStep } from "@/features/onboarding/components/DevicesStep";

export const metadata: Metadata = { title: "Devices" };

export default function Page() {
  return <DevicesStep />;
}
