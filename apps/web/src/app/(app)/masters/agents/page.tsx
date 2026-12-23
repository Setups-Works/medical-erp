import type { Metadata } from "next";
import { AgentsScreen } from "@/features/agents/components/AgentsScreen";

export const metadata: Metadata = { title: "Agents" };

export default function Page() {
  return <AgentsScreen />;
}
