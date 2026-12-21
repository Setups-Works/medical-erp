import type { Metadata } from "next";
import { PartyBalancesScreen } from "@/features/party/components/PartyBalancesScreen";

export const metadata: Metadata = { title: "Receivables" };

export default function Page() {
  return <PartyBalancesScreen kind="customers" />;
}
