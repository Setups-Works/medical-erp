import type { Metadata } from "next";
import { StatementsScreen } from "@/features/finalAccounts/components/StatementsScreen";

export const metadata: Metadata = { title: "Financial statements" };

export default function Page() {
  return <StatementsScreen />;
}
