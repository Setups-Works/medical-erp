import type { Metadata } from "next";
import { BrandsScreen } from "@/features/catalog/components/BrandsScreen";

export const metadata: Metadata = { title: "Brands" };

export default function Page() {
  return <BrandsScreen />;
}
