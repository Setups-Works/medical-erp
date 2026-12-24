"use client";

import { useRouter, useSearchParams } from "next/navigation";
import { useEffect } from "react";
import { Button, Callout, PageHeader, Segmented, Skeleton } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useImportTypes } from "../queries";
import { importHref, resolveType } from "../utils";
import { JobDetail } from "./JobDetail";
import { JobsList } from "./JobsList";
import { UploadCard } from "./UploadCard";

/**
 * Import centre (/admin/imports, PLT-16 + ADM-06). `?type=` picks what to import (the types, their columns and limits
 * all come from the API), `?job=` opens one import (static export: no dynamic segments, ADR-0003). Needs
 * imports.job.view to see anything; imports.job.manage plus the type's own permission (GET /types says `allowed`) to
 * upload, approve, run again or discard. The API checks every call again. Esc goes back from one import to the list.
 */
export function ImportCentreScreen() {
  const params = useSearchParams();
  const router = useRouter();
  const permissions = usePermissions();
  const requestedType = params.get("type");
  const jobId = params.get("job") ?? "";
  const canView = permissions.has("imports.job.view");
  const canManage = permissions.has("imports.job.manage");
  const types = useImportTypes(canView);
  const type = resolveType(types.data, requestedType);
  const showAll = requestedType === "all";

  useEffect(() => {
    if (!jobId) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape" && !e.defaultPrevented) router.push(importHref(requestedType ?? undefined));
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [jobId, requestedType, router]);

  const header = <PageHeader eyebrow="Administration" title="Import centre" description="Bring in records from a spreadsheet: check the file first, then approve." className="mb-0" />;

  if (permissions.isPending) {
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
  if (types.isError) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void types.refetch()}>
              Try again
            </Button>
          }
        >
          {problemMessage(types.error, "Couldn't load what can be imported.")}
        </Callout>
      </div>
    );
  }
  if (types.isPending) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Skeleton className="h-40" />
      </div>
    );
  }
  if (!type) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="info">Nothing can be imported yet.</Callout>
      </div>
    );
  }

  const open = jobId ? (
    <JobDetail
      key={jobId}
      id={jobId}
      types={types.data}
      canManage={canManage}
      onBack={() => router.push(importHref(showAll ? "all" : type.type))}
      onOpenJob={(id) => router.push(importHref(showAll ? "all" : type.type, id))}
    />
  ) : null;

  return (
    <div className="flex flex-col gap-6" data-testid="import-centre">
      {header}
      {types.data.length > 1 && (
        <Segmented
          aria-label="What to import"
          value={showAll ? "all" : type.type}
          onValueChange={(v) => router.replace(importHref(v))}
          options={[{ value: "all", label: "All imports" }, ...types.data.map((t) => ({ value: t.type, label: t.label }))]}
        />
      )}
      {open ?? (
        <>
          {!showAll && <UploadCard key={`upload-${type.type}`} type={type} canManage={canManage} onUploaded={(job) => router.push(importHref(type.type, job.id))} />}
          {showAll && <p className="text-[13px] text-ink-3">Choose an import type above to upload a file.</p>}
          <JobsList key={`jobs-${showAll ? "all" : type.type}`} type={showAll ? undefined : type} onOpen={(job) => router.push(importHref(showAll ? "all" : type.type, job.id))} />
        </>
      )}
    </div>
  );
}
