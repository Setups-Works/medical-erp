import type { Metadata } from "next";
import { TransfersScreen } from "@/features/transfers/components/TransfersScreen";

export const metadata: Metadata = { title: "Stock transfers" };

export default function Page() {
  return <TransfersScreen />;
}
