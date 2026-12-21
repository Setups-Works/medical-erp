import type { Metadata } from "next";
import { IndentsScreen } from "@/features/indents/components/IndentsScreen";

export const metadata: Metadata = { title: "Indents" };

export default function Page() {
  return <IndentsScreen />;
}
