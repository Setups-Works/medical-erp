import type { Metadata } from "next";
import { PartyMergeScreen } from "@/features/party/components/PartyMergeScreen";

export const metadata: Metadata = { title: "Merge duplicate parties" };

export default function Page() {
  return <PartyMergeScreen />;
}
