import type { Metadata } from "next";
import { YearClosingScreen } from "@/features/yearClosing/components/YearClosingScreen";

export const metadata: Metadata = { title: "Financial year closing" };

// PAGES.md /finance/year-closing (PLT-04): period closing and carry-forward.
export default function Page() {
  return <YearClosingScreen />;
}
