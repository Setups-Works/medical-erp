import type { Metadata } from "next";
import { BillingScreen } from "@/features/admin/components/BillingScreen";

export const metadata: Metadata = { title: "Billing & invoices" };

export default function Page() {
  return <BillingScreen />;
}
