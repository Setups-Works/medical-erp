import type { Metadata } from "next";
import { SchemeClaimsScreen } from "@/features/wholesalePlanning/SchemeClaimsScreen";

export const metadata: Metadata = { title: "Scheme claims" };

export default function Page() {
  return <SchemeClaimsScreen />;
}
