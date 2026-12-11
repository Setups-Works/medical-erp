import type { Metadata } from "next";
import { UnitConversionsScreen } from "@/features/catalog/components/UnitConversionsScreen";

export const metadata: Metadata = { title: "Unit conversion" };

export default function Page() {
  return <UnitConversionsScreen />;
}
