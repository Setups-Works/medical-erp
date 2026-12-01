import type { Metadata } from "next";
import { SuppliersScreen } from "@/features/party/components/SuppliersScreen";

export const metadata: Metadata = { title: "Suppliers" };

export default function Page() {
  return <SuppliersScreen />;
}
