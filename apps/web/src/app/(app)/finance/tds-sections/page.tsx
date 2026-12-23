import type { Metadata } from "next";
import { TdsSectionsScreen } from "@/features/financeRegisters/TdsSectionsScreen";

export const metadata: Metadata = { title: "TDS / TCS sections" };

export default function Page() {
  return <TdsSectionsScreen />;
}
