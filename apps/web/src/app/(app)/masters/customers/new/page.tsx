import type { Metadata } from "next";
import { PartyFormScreen } from "@/features/party/components/PartyFormScreen";

export const metadata: Metadata = { title: "Add customer" };

export default function Page() {
  return <PartyFormScreen mode="customer" />;
}
