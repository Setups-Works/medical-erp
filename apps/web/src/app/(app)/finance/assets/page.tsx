import type { Metadata } from "next";
import { FixedAssetsScreen } from "@/features/financeRegisters/FixedAssetsScreen";

export const metadata: Metadata = { title: "Fixed assets" };

export default function Page() {
  return <FixedAssetsScreen />;
}
