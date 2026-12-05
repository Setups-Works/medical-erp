import type { Metadata } from "next";
import { RequireSession } from "@/features/auth/components/RequireSession";
import { ImportTemplatesScreen } from "@/features/admin/imports/components/ImportTemplatesScreen";

export const metadata: Metadata = { title: "Import templates" };

export default function Page() {
  return (
    <RequireSession>
      <ImportTemplatesScreen />
    </RequireSession>
  );
}
