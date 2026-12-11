import type { Metadata } from "next";
import { DebitNotesScreen } from "@/features/returns/components/DebitNotesScreen";

export const metadata: Metadata = { title: "Debit notes" };

export default function Page() {
  return <DebitNotesScreen />;
}
