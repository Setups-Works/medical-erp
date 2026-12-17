import type { Metadata } from "next";
import { BundlesScreen } from "@/features/catalog/components/BundlesScreen";

export const metadata: Metadata = { title: "Bundles / kits" };

export default function Page() {
  return <BundlesScreen />;
}
