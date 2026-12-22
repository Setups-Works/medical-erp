import type { Metadata } from "next";
import { AccessibilityScreen } from "@/features/accessibility/components/AccessibilityScreen";

export const metadata: Metadata = { title: "Accessibility statement" };

export default function Page() {
  return <AccessibilityScreen />;
}
