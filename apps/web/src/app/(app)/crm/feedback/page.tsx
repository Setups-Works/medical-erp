import type { Metadata } from "next";
import { FeedbackScreen } from "@/features/crm/components/FeedbackScreen";

export const metadata: Metadata = { title: "Customer feedback" };

// PAGES.md /crm/feedback (ENG-02): feedback collected from the links on bills.
export default function Page() {
  return <FeedbackScreen />;
}
