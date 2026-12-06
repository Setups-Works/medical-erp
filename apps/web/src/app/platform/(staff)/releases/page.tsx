import type { Metadata } from "next";
import { ReleasesScreen } from "@/features/platform/components/ReleasesScreen";

export const metadata: Metadata = { title: "Feature flags & releases" };

export default function Page() {
  return <ReleasesScreen />;
}
