import type { Metadata } from "next";
import { IntelligenceScreen } from "@/features/intelligence/components/IntelligenceScreen";

export const metadata: Metadata = { title: "Customer and product intelligence" };

// PAGES.md /reports/intelligence (ANX-04, ANX-10): purchase habits, refill prediction, credit and decline flags, dead and declining stock.
export default function Page() {
  return <IntelligenceScreen />;
}
