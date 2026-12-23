import type { Metadata } from "next";
import { CounterPinScreen } from "@/features/counterPin/components/CounterPinScreen";

export const metadata: Metadata = { title: "My counter PIN" };

export default function Page() {
  return <CounterPinScreen />;
}
