import type { Metadata } from "next";
import { DrugClassificationScreen } from "@/features/catalog/components/DrugClassificationScreen";

export const metadata: Metadata = { title: "Drug classification" };

export default function Page() {
  return <DrugClassificationScreen />;
}
