"use client";

import { useState } from "react";
import type { AccountantView } from "@marunthagam/api-client";
import { Callout, DataTable, Pagination, formatDate, type TableColumn } from "@marunthagam/ui";
import { FormSheet } from "@/components/FormSheet";
import { problemMessage } from "@/lib/problem";
import { ACCOUNTANT_PAGE_SIZE, useAccountantViews } from "../queries";

/** Every call the accountant made, newest first: method and path (never what was searched for). */
export function ViewsSheet({ id, name, onClose }: { id: string; name: string; onClose: () => void }) {
  const [page, setPage] = useState(0);
  const views = useAccountantViews(id, page);
  const d = views.data;
  const columns: TableColumn<AccountantView>[] = [
    { key: "at", header: "When", cell: (v) => `${formatDate((v.at ?? "").slice(0, 10))} ${(v.at ?? "").slice(11, 16)} UTC` },
    { key: "path", header: "What they opened", cell: (v) => <span className="break-all">{v.path}</span> },
  ];
  return (
    <FormSheet open title={`What ${name} viewed`} onClose={onClose}>
      <div className="flex flex-col gap-3" data-testid="accountant-views">
        {views.isError ? <Callout tone="critical">{problemMessage(views.error, "Couldn’t load the views.")}</Callout> : (
          <DataTable label="Views" rows={d?.items ?? []} getKey={(v) => v.id ?? ""} columns={columns} loading={views.isPending} emptyTitle="Nothing viewed yet." />
        )}
        <Pagination page={page} size={ACCOUNTANT_PAGE_SIZE} totalItems={d?.totalItems ?? 0} totalPages={d?.totalPages ?? 0} onPageChange={setPage} busy={views.isFetching} noun="views" />
      </div>
    </FormSheet>
  );
}
