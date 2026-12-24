"use client";

import { Callout, PageHeader } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";

export function RegisterPage({ title, description, children }: { title: string; description: string; children: (canPost: boolean) => React.ReactNode }) {
  const permissions = usePermissions();
  const allowed = permissions.has("accounting.books.view");
  return (
    <div className="flex flex-col gap-4">
      <PageHeader eyebrow="Finance" title={title} description={description} />
      {permissions.isPending ? null : allowed ? (
        children(permissions.has("accounting.journal.manage"))
      ) : (
        <Callout tone="warning">You don&rsquo;t have permission to see the books. Ask the business owner if you need it.</Callout>
      )}
    </div>
  );
}
