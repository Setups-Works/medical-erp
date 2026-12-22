import type { Metadata } from "next";
import { DayBookScreen } from "@/features/finance/components/DayBookScreen";

export const metadata: Metadata = { title: "Day book" };

export default function Page() {
  return <DayBookScreen />;
}
