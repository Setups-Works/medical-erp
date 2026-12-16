import type { Metadata } from "next";
import { ReorderScreen } from "@/features/purchase/components/ReorderScreen";

export const metadata: Metadata = { title: "Reorder management" };

export default function Page() {
  return <ReorderScreen />;
}
