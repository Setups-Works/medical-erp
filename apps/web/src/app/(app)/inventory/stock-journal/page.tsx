import type { Metadata } from "next";
import { StockJournalScreen } from "@/features/stock-journal/components/StockJournalScreen";

export const metadata: Metadata = { title: "Stock journal" };

export default function Page() {
  return <StockJournalScreen />;
}
