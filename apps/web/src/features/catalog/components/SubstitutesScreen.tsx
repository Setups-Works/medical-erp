"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useState } from "react";
import { isApiError } from "@marunthagam/api-client";
import type { Substitute } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, EmptyState, Icon, PageHeader, Skeleton } from "@marunthagam/ui";
import { StockItemSheet } from "@/features/inventory/components/StockItemSheet";
import { usePermissions } from "@/hooks/usePermissions";
import { useItemSubstitutes } from "../queries";
import { itemHref, scheduleBadge } from "../utils";

const LIST = "/masters/items/";

/**
 * Substitute medicines (/masters/items/[id]/substitutes, CAT-09), served at /masters/items/substitutes?id= because the
 * static export can't pre-render ids (ADR-0003). Lists the business's other active medicines with the same salts and
 * strengths in the same dosage form (the API decides; the match rule is the builder's, Prakalya to confirm). A medicine
 * with no composition or dosage form says what to fill in instead of an empty list. With inventory.stock.view each row opens
 * that medicine's batches and movements; counter billing offers substitutes itself (POS-16). Needs catalog.item.view. Esc goes back.
 */
export function SubstitutesScreen() {
  const id = useSearchParams().get("id") ?? "";
  const router = useRouter();
  const subs = useItemSubstitutes(id);
  const canStock = usePermissions().has("inventory.stock.view");
  const [stockOf, setStockOf] = useState<{ itemId?: string; itemName?: string } | null>(null);
  const back = id ? itemHref(id) : LIST;

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape" && !e.defaultPrevented) router.push(back);
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [router, back]);

  const name = subs.data?.item?.name;
  const header = (
    <PageHeader
      eyebrow={
        <Link href={back} data-testid="substitutes-back" className="inline-flex items-center gap-1 hover:text-ink">
          <Icon name="arrow-left" />
          {name ? `Back to ${name}` : "Back to medicine details"}
        </Link>
      }
      title="Substitute medicines"
      description={name ? <span data-testid="substitutes-medicine">{name}</span> : undefined}
      className="mb-0"
    />
  );

  if (!id) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">Pick a medicine from the list to see its substitutes.</Callout>
      </div>
    );
  }
  if (subs.isError) {
    const status = isApiError(subs.error) ? subs.error.status : 0;
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout
          tone={status === 403 ? "warning" : "critical"}
          action={
            status !== 404 &&
            status !== 403 && (
              <Button variant="outline" size="sm" data-testid="substitutes-retry" onClick={() => void subs.refetch()}>
                Try again
              </Button>
            )
          }
        >
          {status === 404
            ? "This medicine doesn’t exist. It may have been removed, or the link is wrong."
            : status === 403
              ? "You don’t have permission to see substitutes. Ask the business owner if you need it."
              : "Couldn’t load the substitutes."}
        </Callout>
      </div>
    );
  }
  if (subs.isPending) {
    return (
      <div className="flex flex-col gap-4" aria-busy="true" aria-label="Loading" data-testid="substitutes-loading">
        {header}
        <Skeleton className="h-16" />
        <Skeleton className="h-40" />
      </div>
    );
  }

  const { unavailableReason, truncated } = subs.data;
  const item = subs.data.item ?? {};
  const items = subs.data.items ?? [];
  return (
    <div className="flex flex-col gap-6" data-testid="substitutes">
      {header}
      <Card className="flex flex-col gap-1" data-testid="substitutes-source">
        <h2 className="text-[13.5px] font-medium text-ink">Matching on</h2>
        <dl className="grid gap-x-6 gap-y-1 text-[13px] sm:grid-cols-[8rem_1fr]">
          <dt className="text-ink-3">Composition</dt>
          <dd className="min-w-0 break-words text-ink">{item.composition?.trim() || "Not recorded"}</dd>
          <dt className="text-ink-3">Dosage form</dt>
          <dd className="text-ink">{item.dosageForm?.trim() || "Not recorded"}</dd>
        </dl>
        <p className="text-[12.5px] text-ink-3">Same salts at the same strengths, in the same form. The order the salts are typed in does not matter.</p>
      </Card>

      {unavailableReason ? (
        <div data-testid="substitutes-unavailable">
          <Callout tone="info" action={<Link href={`/masters/items/edit/?id=${encodeURIComponent(id)}`} className="text-[13px] underline underline-offset-2">Edit medicine</Link>}>
            {unavailableReason === "NO_COMPOSITION"
              ? "This medicine has no composition recorded, so its substitutes can’t be found. Add the salts and strength to its details."
              : "This medicine has no dosage form recorded, so its substitutes can’t be found. Add the dosage form to its details."}
          </Callout>
        </div>
      ) : items.length === 0 ? (
        <EmptyState title="No substitutes found. No other active medicine has the same composition in the same dosage form." />
      ) : (
        <section className="flex flex-col gap-2" aria-labelledby="substitutes-title">
          <h2 id="substitutes-title" className="text-[13.5px] font-medium text-ink">
            {items.length} {items.length === 1 ? "substitute" : "substitutes"}
          </h2>
          <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="substitute-list">
            {items.map((s) => (
              <SubstituteRow key={s.id ?? s.name} s={s} onStock={canStock ? () => setStockOf({ itemId: s.id, itemName: s.name }) : undefined} />
            ))}
          </ul>
          {truncated && (
            <p className="text-[12.5px] text-ink-3" data-testid="substitutes-limit">
              Showing the first {items.length}. Search the Medicines list for more.
            </p>
          )}
        </section>
      )}
      <StockItemSheet item={stockOf} onClose={() => setStockOf(null)} />
    </div>
  );
}

function SubstituteRow({ s, onStock }: { s: Substitute; onStock?: () => void }) {
  const schedule = scheduleBadge(s);
  const detail = [s.brand, s.manufacturerName, s.packLabel].filter(Boolean).join(" · ");
  return (
    <li className="flex flex-col gap-1 px-4 py-3" data-testid="substitute-row">
      <div className="flex flex-wrap items-center gap-2">
        <Link href={itemHref(s.id ?? "")} className="text-[13.5px] font-medium text-ink underline-offset-2 hover:underline">
          {s.name}
        </Link>
        {s.code ? <span className="font-mono text-[12.5px] text-ink-4">{s.code}</span> : null}
        <Badge tint={schedule.tint}>{schedule.label}</Badge>
        {s.discontinued ? <Badge tint="amber">Discontinued</Badge> : null}
        {onStock && (
          <Button variant="outline" size="sm" className="ml-auto" onClick={onStock} data-testid="substitute-stock">
            Stock<span className="sr-only"> of {s.name}</span>
          </Button>
        )}
      </div>
      {detail ? <p className="text-[12.5px] text-ink-3">{detail}</p> : null}
      {s.scheduleDiffers ? (
        <p className="text-[12.5px] text-ink-2" data-testid="schedule-differs">
          Its schedule is different from this medicine’s. Check it before you offer it as a replacement.
        </p>
      ) : null}
    </li>
  );
}
