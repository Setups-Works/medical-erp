import type { Metadata } from "next";
import { DestructionScreen } from "@/features/destruction/components/DestructionScreen";

export const metadata: Metadata = { title: "Stock destruction register" };

// PAGES.md /compliance/destruction (CMP-14): expired / damaged stock destroyed: batches, method, witnesses.
export default function Page() {
  return <DestructionScreen />;
}
