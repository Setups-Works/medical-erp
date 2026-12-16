import type { Metadata } from "next";
import { DataStep } from "@/features/onboarding/components/DataStep";

export const metadata: Metadata = { title: "Data" };

export default function Page() {
  return <DataStep />;
}
