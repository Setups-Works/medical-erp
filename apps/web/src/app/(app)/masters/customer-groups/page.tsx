import type { Metadata } from "next";
import { CustomerGroupsScreen } from "@/features/party/components/CustomerGroupsScreen";

export const metadata: Metadata = { title: "Customer groups" };

export default function Page() {
  return <CustomerGroupsScreen />;
}
