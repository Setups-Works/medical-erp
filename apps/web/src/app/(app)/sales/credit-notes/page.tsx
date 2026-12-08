import type { Metadata } from "next";
import { SalesCreditNotesScreen } from "@/features/returns/components/SalesCreditNotesScreen";

export const metadata: Metadata = { title: "Credit notes" };

export default function Page() {
  return <SalesCreditNotesScreen />;
}
