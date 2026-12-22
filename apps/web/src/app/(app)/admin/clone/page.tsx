import type { Metadata } from "next";
import { CloneScreen } from "@/features/branchClone/components/CloneScreen";

export const metadata: Metadata = { title: "Clone set-up" };

// PAGES.md /admin/clone (PLT-31): copy one branch's set-up to another so a new outlet starts configured.
export default function Page() {
  return <CloneScreen />;
}
