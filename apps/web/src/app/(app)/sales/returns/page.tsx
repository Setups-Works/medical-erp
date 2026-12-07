import type { Metadata } from "next";
import { SalesReturnsScreen } from "@/features/returns/components/SalesReturnsScreen";

export const metadata: Metadata = { title: "Sales returns" };

export default function Page() {
  return <SalesReturnsScreen />;
}
