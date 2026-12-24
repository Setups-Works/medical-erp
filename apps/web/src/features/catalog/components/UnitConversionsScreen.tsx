"use client";

import { useState } from "react";
import Link from "next/link";
import type { UnitConversion } from "@marunthagam/api-client";
import { Button, Callout, EmptyState, PageHeader, Skeleton } from "@marunthagam/ui";
import { FormSheet } from "@/components/FormSheet";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useUnitConversions } from "../queries";
import { UnitConversionChains } from "./UnitConversionChains";
import { UnitConversionForm } from "./UnitConversionForm";
import { UnitConversionRow } from "./UnitConversionRow";

/**
 * Unit conversion (/masters/units/conversions, CAT-17): how many of a smaller unit one larger unit holds, so a box is
 * 10 strips and a strip is 10 tablets (and a box 100 tablets). The chains the conversions make are shown first; below
 * them each conversion, with its factor editable and a way to remove one added by mistake. Needs catalog.item.manage;
 * the API checks every call. Not built: medicines using a conversion (loose / strip sale, CAT-05, comes with the
 * medicine's unit fields).
 */
export function UnitConversionsScreen() {
  const permissions = usePermissions();
  const [adding, setAdding] = useState(false);
  const conversions = useUnitConversions();
  const denied = !permissions.isPending && !permissions.isError && !permissions.has("catalog.item.manage");
  const items: UnitConversion[] = conversions.data?.items ?? [];
  const chains = conversions.data?.chains ?? [];

  const header = (
    <PageHeader
      eyebrow="Masters"
      title="Unit conversion"
      description="How many of a smaller unit one larger unit holds: a box is 10 strips, a strip is 10 tablets."
      className="mb-0"
      actions={
        !denied && (
          <Button onClick={() => setAdding(true)} data-testid="add-conversion">
            Add conversion
          </Button>
        )
      }
    />
  );

  if (denied) {
    return (
      <div className="flex flex-col gap-4" data-testid="conversions-denied">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to change unit conversions. Ask the business owner if you need it.</Callout>
      </div>
    );
  }

  return (
    <div className="flex flex-col gap-4" data-testid="conversions">
      {header}
      <p className="text-[12.5px] text-ink-3">
        The units come from <Link href="/masters/units/" className="underline underline-offset-2">Units</Link>. A unit converts into one smaller unit only; longer chains are built by following conversions.
      </p>
      <FormSheet open={adding} title="Add conversion" onClose={() => setAdding(false)}>
        <UnitConversionForm onDone={() => setAdding(false)} />
      </FormSheet>

      {conversions.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void conversions.refetch()} data-testid="conversions-retry">Try again</Button>}>
          {problemMessage(conversions.error, "Couldn't load the unit conversions.")}
        </Callout>
      ) : conversions.isPending ? (
        <Skeleton className="h-40" />
      ) : items.length === 0 ? (
        <EmptyState title="No conversions yet." action={<p className="max-w-sm text-[12.5px] text-ink-3">Add the units first, then say how many strips are in a box or tablets in a strip.</p>} />
      ) : (
        <>
          <UnitConversionChains chains={chains} />
          <h2 className="text-[13.5px] font-medium text-ink">Conversions</h2>
          <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="conversion-list">
            {items.map((c) => (
              <li key={c.id} className="px-4 py-3" data-testid="conversion-row">
                <UnitConversionRow conversion={c} />
              </li>
            ))}
          </ul>
        </>
      )}
    </div>
  );
}
