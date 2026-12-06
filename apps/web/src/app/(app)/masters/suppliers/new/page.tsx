import type { Metadata } from "next";
import { PartyFormScreen } from "@/features/party/components/PartyFormScreen";

export const metadata: Metadata = { title: "Add supplier" };

export default function Page() {
  return <PartyFormScreen mode="supplier" />;
}
