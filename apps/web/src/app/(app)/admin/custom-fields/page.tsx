import type { Metadata } from "next";
import { CustomFieldsScreen } from "@/features/customFields/components/CustomFieldsScreen";

export const metadata: Metadata = { title: "Custom fields" };

// PAGES.md /admin/custom-fields (PLT-30): extra fields on items, parties and documents, defined per business.
export default function Page() {
  return <CustomFieldsScreen />;
}
