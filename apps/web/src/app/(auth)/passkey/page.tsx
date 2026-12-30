import type { Metadata } from "next";
import { DesktopPasskeyScreen } from "@/features/auth/components/DesktopPasskeyScreen";

export const metadata: Metadata = { title: "Use your passkey", robots: { index: false }, referrer: "no-referrer" };

export default function Page() {
  return <DesktopPasskeyScreen />;
}
