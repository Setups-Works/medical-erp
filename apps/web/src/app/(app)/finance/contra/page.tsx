import type { Metadata } from "next";
import { JournalScreen } from "@/features/journal/components/JournalScreen";

export const metadata: Metadata = { title: "Contra entries" };

// PAGES.md /finance/contra (ACX-01): cash / bank transfers. The journal screen (built on /finance/journal) fixed to the contra kind.
export default function Page() {
  return <JournalScreen only="CONTRA" />;
}
