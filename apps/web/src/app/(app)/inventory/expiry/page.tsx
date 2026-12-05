import type { Metadata } from "next";
import { ExpiryScreen } from "@/features/inventory/components/ExpiryScreen";

export const metadata: Metadata = { title: "Expiry dashboard" };

export default function Page() {
  return <ExpiryScreen />;
}
