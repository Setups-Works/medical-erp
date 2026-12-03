import type { Metadata } from "next";
import { ItemMergeScreen } from "@/features/catalog/components/ItemMergeScreen";

export const metadata: Metadata = { title: "Merge duplicate medicines" };

export default function Page() {
  return <ItemMergeScreen />;
}
