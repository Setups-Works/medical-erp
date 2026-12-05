import type { Metadata } from "next";
import { DiscontinuedScreen } from "@/features/catalog/components/DiscontinuedScreen";

export const metadata: Metadata = { title: "Discontinued items" };

export default function Page() {
  return <DiscontinuedScreen />;
}
