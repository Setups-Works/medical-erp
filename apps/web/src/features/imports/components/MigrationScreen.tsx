"use client";

import Link from "next/link";
import { useState } from "react";
import { Button, Callout, Field, PageHeader, Select, Skeleton } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { DataImportRow } from "@/features/onboarding/components/DataImportRow";
import { OpeningCheckCard } from "@/features/onboarding/components/OpeningCheckCard";
import { useImportSources, useImportTypes } from "../queries";
import { inImportOrder } from "../utils";

/**
 * /admin/migration (PLT-26): move from another pharmacy program. Pick the program, then bring its Excel or CSV exports in
 * the right order. Every file goes through the Import centre: dry run with an error report, review, approve.
 */
export function MigrationScreen() {
  const permissions = usePermissions();
  const canView = permissions.has("imports.job.view");
  const types = useImportTypes(canView);
  const sources = useImportSources(canView);
  const [source, setSource] = useState("");
  const header = <PageHeader eyebrow="Administration" title="Data migration" description="Bring your records over from the software you used before." className="mb-0" />;

  if (permissions.isPending || (canView && (types.isPending || sources.isPending))) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Skeleton className="h-40" />
      </div>
    );
  }
  if (!canView) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to see imports. Ask the business owner if you need it.</Callout>
      </div>
    );
  }
  if (types.isError || sources.isError) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void Promise.all([types.refetch(), sources.refetch()])}>Try again</Button>}>
          {problemMessage(types.error ?? sources.error, "Couldn't load the importers.")}
        </Callout>
      </div>
    );
  }

  const items = sources.data?.items ?? [];
  const list = inImportOrder(types.data ?? []);

  return (
    <div className="flex flex-col gap-5">
      {header}
      {sources.data?.enabled ? (
        <Field label="Software you are moving from" hint="Its column names are read for you. They are not yet checked against real files, so look at the dry run before you approve." className="max-w-sm">
          <Select value={source} onValueChange={setSource} placeholder="Choose the software" options={items.map((s) => ({ value: s.code ?? "", label: s.label ?? "" }))} data-testid="migration-source" />
        </Field>
      ) : (
        <Callout tone="info">
          <span data-testid="migration-off">
            Reading other software&rsquo;s column names is switched off. Turn on &ldquo;Import files from other pharmacy software&rdquo; in{" "}
            <Link href="/admin/" className="font-medium underline underline-offset-2">Settings</Link>, or copy your data into our templates below.
          </span>
        </Callout>
      )}
      <section className="flex flex-col gap-2" aria-labelledby="migration-types-title">
        <h2 id="migration-types-title" className="text-[14px] font-medium text-ink">Bring things in this order</h2>
        {list.length === 0 ? (
          <p className="text-[13px] text-ink-3">There is nothing you can import.</p>
        ) : (
          <ul className="flex flex-col divide-y divide-line rounded-tile shadow-[inset_0_0_0_1px_var(--line)]" data-testid="migration-types">
            {list.map((t) => (
              <DataImportRow key={t.type} type={t} source={source || undefined} />
            ))}
          </ul>
        )}
        <p className="text-[12.5px] text-ink-3">Export each list from your old software to Excel or CSV. A file is only checked when you upload it: problem rows are listed for you to download and fix, and nothing is saved until you approve.</p>
      </section>
      <OpeningCheckCard />
    </div>
  );
}
