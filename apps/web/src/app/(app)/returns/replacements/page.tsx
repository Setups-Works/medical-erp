import type { Metadata } from "next";
import { ReplacementsScreen } from "@/features/replacements/components/ReplacementsScreen";

export const metadata: Metadata = { title: "Replacements" };

export default function Page() {
  return <ReplacementsScreen />;
}
