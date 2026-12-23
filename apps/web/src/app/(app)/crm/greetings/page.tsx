import type { Metadata } from "next";
import { GreetingsScreen } from "@/features/crm/components/GreetingsScreen";

export const metadata: Metadata = { title: "Greetings" };

export default function Page() {
  return <GreetingsScreen />;
}
