"use client";

import { useState } from "react";
import { Button, Callout, Checkbox, PageHeader } from "@meno/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useCategories, useStorageConditions } from "../queries";
import { KIND_CATEGORY, KIND_THERAPEUTIC_CLASS } from "../utils";
import { CategoryGroups } from "./CategoryGroups";
import { StorageConditions } from "./StorageConditions";

/**
 * Medicine categories (/masters/categories, CAT-06): categories and therapeutic classes (two levels each) and storage
 * conditions, added, renamed and made inactive here. Needs catalog.item.manage (OW BM IM); the API checks every call.
 * Medicines will point at these once the Add medicine page carries the fields (CAT-25).
 */
export function CategoriesScreen() {
  const permissions = usePermissions();
  const categories = useCategories();
  const storage = useStorageConditions();
  const [showInactive, setShowInactive] = useState(false);
  const denied = !permissions.isPending && !permissions.isError && !permissions.has("catalog.item.manage");

  const header = <PageHeader title="Medicine categories" description="How medicines are grouped and stored." className="mb-0" />;

  if (denied) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to change medicine categories. Ask the business owner if you need it.</Callout>
      </div>
    );
  }
  if (categories.isError || storage.isError) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void Promise.all([categories.refetch(), storage.refetch()])}>
              Try again
            </Button>
          }
        >
          {problemMessage(categories.error ?? storage.error, "Couldn't load the categories.")}
        </Callout>
      </div>
    );
  }

  return (
    <div className="flex flex-col gap-4">
      {header}
      <label className="flex min-h-8 w-fit cursor-pointer items-center gap-2 text-[13px] text-ink-2 pointer-coarse:min-h-10">
        <Checkbox checked={showInactive} onChange={(e) => setShowInactive(e.target.checked)} />
        Show inactive
      </label>
      <div className="grid gap-4 lg:grid-cols-2">
        <CategoryGroups kind={KIND_CATEGORY} title="Categories" noun="category" rows={categories.data} loading={categories.isPending} showInactive={showInactive} />
        <CategoryGroups kind={KIND_THERAPEUTIC_CLASS} title="Therapeutic classes" noun="therapeutic class" rows={categories.data} loading={categories.isPending} showInactive={showInactive} />
      </div>
      <StorageConditions rows={storage.data} loading={storage.isPending} showInactive={showInactive} />
    </div>
  );
}
