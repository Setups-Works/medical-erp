import type { Metadata } from "next";
import { CustomerHistoryFinder } from "@/features/crm/components/CustomerHistoryFinder";

export const metadata: Metadata = { title: "Customer history" };

export default function Page() {
  return <CustomerHistoryFinder />;
}
