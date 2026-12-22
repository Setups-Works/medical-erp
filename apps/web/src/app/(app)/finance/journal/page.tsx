import type { Metadata } from "next";
import { JournalScreen } from "@/features/journal/components/JournalScreen";

export const metadata: Metadata = { title: "Journal entries" };

// PAGES.md /finance/journal (ACX-01): journal, contra, receipt and payment vouchers.
export default function Page() {
  return <JournalScreen />;
}
