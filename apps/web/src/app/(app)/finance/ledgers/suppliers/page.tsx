import type { Metadata } from "next";
import { PartyBalancesScreen } from "@/features/party/components/PartyBalancesScreen";

export const metadata: Metadata = { title: "Payables" };

export default function Page() {
  return <PartyBalancesScreen kind="suppliers" />;
}
