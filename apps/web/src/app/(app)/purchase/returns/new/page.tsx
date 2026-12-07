import type { Metadata } from "next";
import { NewReturnScreen } from "@/features/returns/components/NewReturnScreen";

export const metadata: Metadata = { title: "New purchase return" };

export default function Page() {
  return <NewReturnScreen />;
}
