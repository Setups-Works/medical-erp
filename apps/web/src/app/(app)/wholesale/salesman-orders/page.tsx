import type { Metadata } from "next";
import { SalesmanOrdersScreen } from "@/features/fieldSales/components/SalesmanOrdersScreen";

export const metadata: Metadata = { title: "Salesman orders" };

export default function Page() {
  return <SalesmanOrdersScreen />;
}
