import type { Metadata } from "next";
import { TrustScreen } from "@/features/trust/components/TrustScreen";

export const metadata: Metadata = { title: "Trust centre" };

export default function Page() {
  return <TrustScreen />;
}
