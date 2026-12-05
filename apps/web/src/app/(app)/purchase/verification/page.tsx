import type { Metadata } from "next";
import { PurchaseVerificationScreen } from "@/features/purchase/components/PurchaseVerificationScreen";

export const metadata: Metadata = { title: "Purchase verification" };

export default function Page() {
  return <PurchaseVerificationScreen />;
}
