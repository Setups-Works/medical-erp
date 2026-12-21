import type { Metadata } from "next";
import { Suspense } from "react";
import { PartyRegisterScreen } from "@/features/party/components/PartyRegisterScreen";

export const metadata: Metadata = { title: "Register your business" };

export default function Page() {
  return (
    <Suspense>
      <PartyRegisterScreen />
    </Suspense>
  );
}
