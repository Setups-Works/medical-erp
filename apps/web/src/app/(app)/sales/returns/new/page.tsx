import type { Metadata } from "next";
import { NewSalesReturnScreen } from "@/features/returns/components/NewSalesReturnScreen";

export const metadata: Metadata = { title: "Create sales return" };

export default function Page() {
  return <NewSalesReturnScreen />;
}
