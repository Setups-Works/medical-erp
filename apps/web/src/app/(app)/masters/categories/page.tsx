import type { Metadata } from "next";
import { CategoriesScreen } from "@/features/catalog/components/CategoriesScreen";

export const metadata: Metadata = { title: "Medicine categories" };

export default function Page() {
  return <CategoriesScreen />;
}
