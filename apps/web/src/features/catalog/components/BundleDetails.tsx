"use client";

import Link from "next/link";
import { useState } from "react";
import { toast } from "sonner";
import type { Bundle } from "@marunthagam/api-client";
import { Badge, Button, Callout, ConfirmDialog } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { BUNDLE_NOT_BUILT, BUNDLE_VERSION_CONFLICT, bundleToUpdateRequest, componentIssue, isForbidden, isVersionConflict, unusableCount } from "../bundles";
import { useUpdateBundle } from "../bundleQueries";
import { itemHref } from "../utils";

/**
 * One bundle in the drawer: its facts, each component with its quantity (and a badge when the medicine has gone inactive or
 * been discontinued since), and, with catalog.bundle.manage, Edit and Make inactive / Make active (each asks first).
 * Making a bundle inactive keeps it and its components; making it active again checks every component.
 */
export function BundleDetails({ bundle, canManage, onEdit, onChanged }: { bundle: Bundle; canManage: boolean; onEdit: () => void; onChanged: (saved: Bundle) => void }) {
  const update = useUpdateBundle();
  const [asking, setAsking] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const active = bundle.active ?? true;
  const components = bundle.components ?? [];
  const broken = unusableCount(components);

  const applyChange = async () => {
    setError(null);
    try {
      const saved = await update.mutateAsync({ id: bundle.id ?? "", body: bundleToUpdateRequest(bundle, !active), version: bundle.version ?? 0 });
      toast.success(active ? `${saved.name} is now inactive.` : `${saved.name} is active again.`);
      setAsking(false);
      onChanged(saved);
    } catch (e) {
      setError(isVersionConflict(e) ? BUNDLE_VERSION_CONFLICT : isForbidden(e) ? "You don't have permission to change bundles." : problemMessage(e, "Couldn't save the bundle."));
    }
  };

  return (
    <div className="flex flex-col gap-4" data-testid="bundle-details">
      <div className="flex flex-wrap items-center gap-2">
        <span className="font-display text-[17px] font-semibold text-ink">{bundle.name}</span>
        <Badge tint={active ? "green" : "slate"}>{active ? "Active" : "Inactive"}</Badge>
      </div>
      <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-1 text-[13.5px]">
        <dt className="text-ink-3">Code</dt>
        <dd className="font-mono text-ink">{bundle.code ?? "—"}</dd>
        <dt className="text-ink-3">Barcode</dt>
        <dd className="font-mono text-ink">{bundle.barcode ?? "—"}</dd>
      </dl>

      <section className="flex flex-col gap-2" aria-label="Medicines in this bundle">
        <h3 className="text-[13.5px] font-medium text-ink">Medicines in this bundle</h3>
        {broken > 0 && active && (
          <Callout tone="warning" data-testid="bundle-unusable">
            {broken === 1 ? "One medicine here is no longer usable" : `${broken} medicines here are no longer usable`}. Change it before this bundle is used for a sale.
          </Callout>
        )}
        <ul className="flex flex-col divide-y divide-line rounded-tile shadow-[inset_0_0_0_1px_var(--line)]" data-testid="bundle-component-list">
          {components.map((c) => {
            const issue = componentIssue(c);
            return (
              <li key={c.itemId} className="flex flex-wrap items-center gap-x-3 gap-y-1 px-3 py-2">
                <span className="min-w-0 flex-1 text-[13.5px] break-words text-ink">
                  {c.itemId ? (
                    <Link href={itemHref(c.itemId)} className="underline-offset-2 hover:underline" title="Medicine details">
                      {c.itemName}
                    </Link>
                  ) : (
                    c.itemName
                  )}
                  {c.itemCode && <span className="ml-2 font-mono text-[12px] text-ink-4">{c.itemCode}</span>}
                </span>
                {issue && <Badge tint="slate">{issue}</Badge>}
                <span className="text-[13.5px] tabular-nums text-ink-2">× {c.qty}</span>
              </li>
            );
          })}
        </ul>
      </section>

      <Callout tone="info">{BUNDLE_NOT_BUILT}</Callout>

      {canManage && (
        <div className="flex flex-wrap items-center justify-end gap-1">
          <Button variant="outline" size="sm" onClick={() => { setError(null); setAsking(true); }} data-testid="bundle-toggle-active">
            {active ? "Make inactive" : "Make active"}
          </Button>
          <Button size="sm" onClick={onEdit} data-testid="bundle-edit">
            Edit
          </Button>
        </div>
      )}

      <ConfirmDialog
        open={asking}
        onOpenChange={(o) => !o && setAsking(false)}
        title={active ? "Make this bundle inactive?" : "Make this bundle active again?"}
        description={
          <>
            {active ? `${bundle.name} stays in the list under Inactive with its medicines, for the record. You can make it active again later.` : `${bundle.name} comes back into use. Every medicine in it must still be active and not discontinued.`}
            {error && (
              <span className="mt-2 block text-critical" role="alert">
                {error}
              </span>
            )}
          </>
        }
        confirmLabel={active ? "Make inactive" : "Make active"}
        tone={active ? "destructive" : "default"}
        pending={update.isPending}
        onConfirm={() => void applyChange()}
      />
    </div>
  );
}
