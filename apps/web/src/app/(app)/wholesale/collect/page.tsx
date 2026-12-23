import type { Metadata } from "next";
import { CollectScreen } from "@/features/payment/components/CollectScreen";

export const metadata: Metadata = { title: "Collect payments" };

export default function Page() {
  return <CollectScreen />;
}
