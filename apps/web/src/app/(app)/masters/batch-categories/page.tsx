import type { Metadata } from "next";
import { BatchCategoriesScreen } from "@/features/inventory/components/BatchCategoriesScreen";

export const metadata: Metadata = { title: "Batch categories" };

export default function Page() {
  return <BatchCategoriesScreen />;
}
