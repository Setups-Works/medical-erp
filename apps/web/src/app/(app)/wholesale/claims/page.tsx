import type { Metadata } from "next";
import { CustomerClaimsScreen } from "@/features/returns/components/CustomerClaimsScreen";

export const metadata: Metadata = { title: "Customer claims" };

export default function Page() {
  return <CustomerClaimsScreen />;
}
