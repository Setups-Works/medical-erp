import type { Metadata } from "next";
import { RoutesScreen } from "@/features/wholesalePlanning/RoutesScreen";

export const metadata: Metadata = { title: "Route management" };

export default function Page() {
  return <RoutesScreen />;
}
