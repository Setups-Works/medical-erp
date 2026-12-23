import type { Metadata } from "next";
import { BrandingScreen } from "@/features/branding/components/BrandingScreen";

export const metadata: Metadata = { title: "Branding" };

export default function Page() {
  return <BrandingScreen />;
}
