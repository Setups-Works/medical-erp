import type { Metadata } from "next";
import { FreeQtySchemesScreen } from "@/features/pricing/components/FreeQtySchemesScreen";

export const metadata: Metadata = { title: "Free quantity" };

export default function Page() {
  return <FreeQtySchemesScreen />;
}
