import type { Metadata } from "next";
import { ExportMedicinesScreen } from "@/features/catalog/components/ExportMedicinesScreen";

export const metadata: Metadata = { title: "Export medicines" };

export default function Page() {
  return <ExportMedicinesScreen />;
}
