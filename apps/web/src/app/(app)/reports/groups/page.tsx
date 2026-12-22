import type { Metadata } from "next";
import { GroupRegisterScreen } from "@/features/reports/components/GroupRegisterScreen";

export const metadata: Metadata = { title: "Group register" };

export default function Page() {
  return <GroupRegisterScreen />;
}
