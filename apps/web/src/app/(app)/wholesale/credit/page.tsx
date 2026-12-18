import type { Metadata } from "next";
import { CreditLimitScreen } from "@/features/credit/components/CreditLimitScreen";

export const metadata: Metadata = { title: "Customer credit limit" };

// PAGES.md route /wholesale/credit (PTY-07). A second row on this route (Credit limit management, WHS-04 / PTY-34: limits by
// open-bill count and bill age) is a later page; this one is the credit limit and credit days by value, with overrides.
export default function Page() {
  return <CreditLimitScreen />;
}
