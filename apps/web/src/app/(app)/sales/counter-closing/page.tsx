import type { Metadata } from "next";
import { CounterClosingScreen } from "@/features/cashshift/components/CounterClosingScreen";

export const metadata: Metadata = { title: "Counter closing" };

export default function Page() {
  return <CounterClosingScreen />;
}
