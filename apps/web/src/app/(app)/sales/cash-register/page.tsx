import type { Metadata } from "next";
import { CashRegisterScreen } from "@/features/cashshift/components/CashRegisterScreen";

export const metadata: Metadata = { title: "Cash register" };

export default function Page() {
  return <CashRegisterScreen />;
}
