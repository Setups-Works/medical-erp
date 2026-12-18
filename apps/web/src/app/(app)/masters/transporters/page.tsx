import type { Metadata } from "next";
import { TransportersScreen } from "@/features/sales/components/TransportersScreen";

export const metadata: Metadata = { title: "Transporters" };

export default function Page() {
  return <TransportersScreen />;
}
