import type { Metadata } from "next";
import { OutstandingByAreaScreen } from "@/features/reports/components/OutstandingByAreaScreen";

export const metadata: Metadata = { title: "Outstanding by area / route" };

export default function Page() {
  return <OutstandingByAreaScreen />;
}
