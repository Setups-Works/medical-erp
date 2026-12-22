import type { Metadata } from "next";
import { StockStatementScreen } from "@/features/stock-statement/components/StockStatementScreen";

export const metadata: Metadata = { title: "Stock & sales statement" };

// PAGES.md /wholesale/stock-sales-statement (WHS-17): secondary sales per company for a month, with CSV and email.
export default function Page() {
  return <StockStatementScreen />;
}
