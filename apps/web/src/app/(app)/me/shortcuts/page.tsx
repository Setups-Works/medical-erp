import type { Metadata } from "next";
import { MyShortcutsScreen } from "@/features/shortcuts/components/MyShortcutsScreen";

export const metadata: Metadata = { title: "My keyboard shortcuts" };

export default function Page() {
  return <MyShortcutsScreen />;
}
