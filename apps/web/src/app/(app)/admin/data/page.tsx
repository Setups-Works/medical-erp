import type { Metadata } from "next";
import { DataResidencyScreen } from "@/features/dataResidency/components/DataResidencyScreen";

export const metadata: Metadata = { title: "Data & residency" };

// PAGES.md /admin/data (PLT-37): where the data lives, what the law makes the business keep, and leaving with a full export and a deletion certificate.
export default function Page() {
  return <DataResidencyScreen />;
}
