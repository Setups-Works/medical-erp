import type { Metadata } from "next";
import { RateNotesScreen } from "@/features/rateNotes/components/RateNotesScreen";

export const metadata: Metadata = { title: "Rate-difference notes" };

// PAGES.md /finance/notes (ACC-15): financial credit / debit notes without stock.
export default function Page() {
  return <RateNotesScreen />;
}
