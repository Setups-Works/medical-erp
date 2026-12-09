import type { Metadata } from "next";
import { SalesmenScreen } from "@/features/sales/components/SalesmenScreen";

export const metadata: Metadata = { title: "Salesman management" };

export default function Page() {
  return <SalesmenScreen />;
}
