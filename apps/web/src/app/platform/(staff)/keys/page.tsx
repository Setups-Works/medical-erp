import type { Metadata } from "next";
import { KeysScreen } from "@/features/platform/components/KeysScreen";

export const metadata: Metadata = { title: "Keys & secrets" };

export default function Page() {
  return <KeysScreen />;
}
