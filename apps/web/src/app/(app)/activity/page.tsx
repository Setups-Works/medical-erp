import type { Metadata } from "next";
import { ActivityScreen } from "@/features/activity/components/ActivityScreen";

export const metadata: Metadata = { title: "Activity timeline" };

export default function Page() {
  return <ActivityScreen />;
}
