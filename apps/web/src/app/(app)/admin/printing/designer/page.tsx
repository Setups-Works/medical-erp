import type { Metadata } from "next";
import { PrintDesignerScreen } from "@/features/printDesigner/components/PrintDesignerScreen";

export const metadata: Metadata = { title: "Print designer" };

// PAGES.md /admin/printing/designer (DOC-05): fields, logo, terms and copies per document.
export default function Page() {
  return <PrintDesignerScreen />;
}
