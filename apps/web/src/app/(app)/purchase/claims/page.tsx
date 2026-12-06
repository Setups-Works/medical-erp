import type { Metadata } from "next";
import { SupplierClaimsScreen } from "@/features/returns/components/SupplierClaimsScreen";

export const metadata: Metadata = { title: "Supplier claims" };

export default function Page() {
  return <SupplierClaimsScreen />;
}
