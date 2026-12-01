import type { Metadata } from "next";
import { UnitsScreen } from "@/features/catalog/components/UnitsScreen";

export const metadata: Metadata = { title: "Units" };

export default function Page() {
  return <UnitsScreen />;
}
