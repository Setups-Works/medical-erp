import type { Metadata } from "next";
import { MedicinesScreen } from "@/features/catalog/components/MedicinesScreen";

export const metadata: Metadata = { title: "Medicines" };

export default function Page() {
  return <MedicinesScreen />;
}
