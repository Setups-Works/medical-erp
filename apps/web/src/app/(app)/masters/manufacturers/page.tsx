import type { Metadata } from "next";
import { ManufacturersScreen } from "@/features/catalog/components/ManufacturersScreen";

export const metadata: Metadata = { title: "Manufacturers" };

export default function Page() {
  return <ManufacturersScreen />;
}
