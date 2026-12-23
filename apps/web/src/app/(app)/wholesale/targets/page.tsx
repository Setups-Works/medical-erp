import type { Metadata } from "next";
import { SalesTargetsScreen } from "@/features/salesTargets/components/SalesTargetsScreen";

export const metadata: Metadata = { title: "Sales targets" };

export default function Page() {
  return <SalesTargetsScreen />;
}
