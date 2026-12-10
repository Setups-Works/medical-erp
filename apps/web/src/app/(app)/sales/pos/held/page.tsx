import type { Metadata } from "next";
import { SuspendedBillsScreen } from "@/features/sales/components/SuspendedBillsScreen";

export const metadata: Metadata = { title: "Suspended bills" };

export default function Page() {
  return <SuspendedBillsScreen />;
}
