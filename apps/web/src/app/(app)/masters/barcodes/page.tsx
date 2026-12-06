import type { Metadata } from "next";
import { BarcodesScreen } from "@/features/catalog/components/BarcodesScreen";

export const metadata: Metadata = { title: "Barcodes" };

export default function Page() {
  return <BarcodesScreen />;
}
