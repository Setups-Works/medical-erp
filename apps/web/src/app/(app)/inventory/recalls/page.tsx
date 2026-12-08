import type { Metadata } from "next";
import { BatchRecallsScreen } from "@/features/inventory/components/BatchRecallsScreen";

export const metadata: Metadata = { title: "Batch recalls" };

export default function Page() {
  return <BatchRecallsScreen />;
}
