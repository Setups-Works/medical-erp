import type { Metadata } from "next";
import { PurchaseImportScreen } from "@/features/purchase/components/PurchaseImportScreen";

export const metadata: Metadata = { title: "Purchase import" };

export default function Page() {
  return <PurchaseImportScreen />;
}
