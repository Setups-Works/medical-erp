import type { Metadata } from "next";
import { AgingScreen } from "@/features/inventory/components/AgingScreen";

export const metadata: Metadata = { title: "Stock aging report" };

export default function Page() {
  return <AgingScreen report />;
}
