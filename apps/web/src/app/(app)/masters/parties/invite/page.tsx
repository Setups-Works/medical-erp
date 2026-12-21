import type { Metadata } from "next";
import { PartyInvitesScreen } from "@/features/party/components/PartyInvitesScreen";

export const metadata: Metadata = { title: "Registration links" };

export default function Page() {
  return <PartyInvitesScreen />;
}
