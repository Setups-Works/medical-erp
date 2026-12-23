import type { Metadata } from "next";
import { ReallocationScreen } from "@/features/reallocation/components/ReallocationScreen";

export const metadata: Metadata = { title: "Stock reallocation" };

export default function Page() {
  return <ReallocationScreen />;
}
