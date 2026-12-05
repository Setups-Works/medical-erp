import type { Metadata } from "next";
import { SupplierWisePurchaseScreen } from "@/features/reports/components/SupplierWisePurchaseScreen";

export const metadata: Metadata = { title: "Supplier-wise purchase" };

export default function Page() {
  return <SupplierWisePurchaseScreen />;
}
