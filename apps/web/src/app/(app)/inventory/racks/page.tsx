import type { Metadata } from "next";
import { RacksScreen } from "@/features/inventory/components/RacksScreen";

export const metadata: Metadata = { title: "Rack management" };

export default function Page() {
  return <RacksScreen />;
}
