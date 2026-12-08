import type { Metadata } from "next";
import { BannedDrugsScreen } from "@/features/compliance/components/BannedDrugsScreen";

export const metadata: Metadata = { title: "Banned & recalled drugs" };

export default function Page() {
  return <BannedDrugsScreen />;
}
