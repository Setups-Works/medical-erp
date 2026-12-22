import type { Metadata } from "next";
import { PostingRulesScreen } from "@/features/finance/components/PostingRulesScreen";

export const metadata: Metadata = { title: "Posting rules" };

// PAGES.md /finance/posting-rules (ACX-17, ACC-04): which ledgers each document posts to.
export default function Page() {
  return <PostingRulesScreen />;
}
