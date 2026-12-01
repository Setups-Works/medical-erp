import type { Metadata } from "next";
import { CustomersScreen } from "@/features/party/components/CustomersScreen";

export const metadata: Metadata = { title: "Customers" };

export default function Page() {
  return <CustomersScreen />;
}
