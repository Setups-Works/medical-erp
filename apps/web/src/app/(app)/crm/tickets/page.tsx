import type { Metadata } from "next";
import { TicketsScreen } from "@/features/crm/components/TicketsScreen";

export const metadata: Metadata = { title: "Support tickets" };

// PAGES.md /crm/tickets (CRM-07): customer issues beyond complaints.
export default function Page() {
  return <TicketsScreen />;
}
