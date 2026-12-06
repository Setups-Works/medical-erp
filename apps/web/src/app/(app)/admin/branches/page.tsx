import type { Metadata } from "next";
import { BranchesScreen } from "@/features/branches/components/BranchesScreen";

export const metadata: Metadata = { title: "Branches" };

export default function Page() {
  return <BranchesScreen />;
}
