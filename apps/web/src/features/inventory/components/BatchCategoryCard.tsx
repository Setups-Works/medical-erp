"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { BatchDetail } from "@marunthagam/api-client";
import { Button, Callout, Card, Field, Select } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useBatchCategories, useChangeBatchCategory } from "../queries";
import { BATCH_CATEGORY_MANAGE, NO_BATCH_CATEGORY } from "../utils";

/**
 * The batch category of one batch (IJX-03) on Batch details. Everyone who may see the batch sees its category; people with
 * inventory.batchcategory.manage can pick another (only active categories are offered) or none, and save. Only this
 * batch row changes. The version seen is sent, so a newer change by someone else is kept and the screen says so.
 */
export function BatchCategoryCard({ batch }: { batch: BatchDetail }) {
  const canManage = usePermissions().has(BATCH_CATEGORY_MANAGE);
  const current = batch.categoryId ?? NO_BATCH_CATEGORY;
  const [choice, setChoice] = useState(current);
  const [error, setError] = useState<string>();
  const categories = useBatchCategories({ active: true }, 0, canManage);
  const change = useChangeBatchCategory(batch.id ?? "");

  // The batch's own category stays in the list even if it was switched off since, so the box never shows a blank.
  const options = [
    { value: NO_BATCH_CATEGORY, label: "No category" },
    ...(categories.data?.items ?? []).map((c) => ({ value: c.id ?? "", label: `${c.name} (${c.code})` })),
  ];
  if (batch.categoryId && !options.some((o) => o.value === batch.categoryId)) options.push({ value: batch.categoryId, label: `${batch.categoryName} (${batch.categoryCode})` });

  const save = async () => {
    setError(undefined);
    try {
      await change.mutateAsync({ categoryId: choice === NO_BATCH_CATEGORY ? undefined : choice, version: batch.version ?? 0 });
      toast.success(choice === NO_BATCH_CATEGORY ? `Batch ${batch.batchNo} has no category now.` : `Batch ${batch.batchNo} is in a category now.`);
    } catch (e) {
      setError(problemMessage(e, "Couldn't change the category. Try again."));
    }
  };

  return (
    <Card className="flex flex-col items-start gap-3" data-testid="batch-category-card">
      <div>
        <h2 className="text-[13.5px] font-medium text-ink">Batch category</h2>
        <p className="text-[12.5px] text-ink-3" data-testid="batch-category-current">
          {batch.categoryId ? `${batch.categoryName} (${batch.categoryCode})` : "No category."} Used to group stock in reports. Applies to this batch in this branch only.
        </p>
      </div>
      {canManage && (
        <>
          <Field label="Category" className="w-full max-w-[360px]">
            <Select value={choice} onValueChange={setChoice} options={options} />
          </Field>
          {categories.isError && <Callout tone="warning">Couldn&rsquo;t load the categories. Reload the page to try again.</Callout>}
          {error && (
            <Callout tone="critical" className="w-full max-w-[560px]">
              {error}
            </Callout>
          )}
          <Button variant="outline" size="sm" onClick={() => void save()} disabled={change.isPending || choice === current} data-testid="batch-category-save">
            Save category
          </Button>
        </>
      )}
    </Card>
  );
}
