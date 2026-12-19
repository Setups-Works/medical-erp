import type { Metadata } from "next";
import { MigrationScreen } from "@/features/imports/components/MigrationScreen";

export const metadata: Metadata = { title: "Data migration" };

export default function Page() {
  return <MigrationScreen />;
}
