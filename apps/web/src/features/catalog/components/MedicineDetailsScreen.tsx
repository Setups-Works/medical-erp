"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { CustomFieldsCard } from "@/features/customFields/components/CustomFieldsCard";
import { useEffect, useState } from "react";
import { isApiError, type ItemDetail } from "@meno/api-client";
import { Badge, Button, Callout, Card, EmptyState, PageHeader, Skeleton, formatDate } from "@meno/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useItem, useItemHistory } from "../queries";
import { DrugReference } from "./DrugReference";
import { ItemDefaultsCard } from "./ItemDefaultsCard";
import { ItemImages } from "./ItemImages";
import { itemHistoryHref } from "../historyUtils";
import { changeLines, editItemHref, itemHref, itemSubstitutesHref, packText, scheduleBadge } from "../utils";

const LIST = "/masters/items/";

/**
 * Medicine details (/masters/items/[id], CAT-20), served at /masters/items/detail?id= because the static export can't
 * pre-render ids (ADR-0003). Shows the medicine's profile and who changed it. Stock by branch, batches and
 * substitutes need the inventory and substitute masters, which are not built yet: those sections say so instead of
 * showing numbers. Needs catalog.item.view; "Edit medicine" shows only with catalog.item.manage. Esc goes back.
 */
export function MedicineDetailsScreen() {
  const id = useSearchParams().get("id") ?? "";
  const router = useRouter();
  const permissions = usePermissions();
  const item = useItem(id);
  // A merged medicine is final: the API refuses edits (CATALOG_ITEM_MERGED), so the button is not offered.
  const canEdit = permissions.has("catalog.item.manage") && !item.data?.mergedIntoId;

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape" && !e.defaultPrevented) router.push(LIST);
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [router]);

  const header = (
    <PageHeader
      eyebrow={
        <Link href={LIST} className="hover:text-ink">
          Medicines
        </Link>
      }
      title={item.data?.name ?? "Medicine details"}
      actions={
        canEdit && id ? (
          <Link href={editItemHref(id)} data-testid="item-edit-link" className="inline-flex h-8 items-center rounded-ctl border border-line px-3 text-[13px] font-medium text-ink hover:bg-hover pointer-coarse:h-10">
            Edit medicine
          </Link>
        ) : undefined
      }
      className="mb-0"
    />
  );

  if (!id) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">Pick a medicine from the list to see its details.</Callout>
      </div>
    );
  }
  if (item.isError) {
    const notFound = isApiError(item.error) && item.error.status === 404;
    const denied = isApiError(item.error) && item.error.status === 403;
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout
          tone="critical"
          action={
            !notFound && !denied && (
              <Button variant="outline" size="sm" onClick={() => void item.refetch()}>
                Try again
              </Button>
            )
          }
        >
          {notFound ? "This medicine doesn't exist. It may have been removed, or the link is wrong." : denied ? "You don't have permission to see medicines. Ask the business owner if you need it." : problemMessage(item.error, "Couldn't load this medicine.")}
        </Callout>
      </div>
    );
  }
  if (item.isPending) {
    return (
      <div className="flex flex-col gap-4" aria-busy="true" aria-label="Loading">
        {header}
        <Skeleton className="h-48" />
        <Skeleton className="h-32" />
      </div>
    );
  }

  return (
    <div className="flex flex-col gap-6" data-testid="item-details">
      {header}
      {item.data.discontinuedAt && <DiscontinuedNotice item={item.data} />}
      {item.data.mergedIntoId && (
        <div data-testid="item-merged-banner">
        <Callout tone="info">
          Merged into{" "}
          <Link href={itemHref(item.data.mergedIntoId)} className="font-medium underline underline-offset-2" data-testid="item-merged-link">
            {item.data.mergedIntoName ?? "another medicine"}
          </Link>
          {item.data.mergedAt ? ` on ${formatDate(item.data.mergedAt)}` : ""}. This medicine is inactive and can’t be edited or reactivated.
        </Callout>
        </div>
      )}
      <Profile item={item.data} />
      <ItemImages id={id} />
      <ItemDefaultsCard id={id} />
      <CustomFieldsCard target="ITEM" recordId={id} />
      <div className="grid gap-4 lg:grid-cols-3">
        <Section title="Stock by branch" empty="Stock by branch appears here once purchases and stock are in." />
        <Section title="Batches" empty="Batches, expiry and rates appear here once purchases are in." />
        <Card className="flex flex-col gap-2">
          <h2 className="text-[13.5px] font-medium text-ink">Substitutes</h2>
          <p className="text-[13px] text-ink-3">Other medicines with the same salts, strength and dosage form.</p>
          <Link href={itemSubstitutesHref(id)} data-testid="item-substitutes-link" className="text-[13px] text-ink-2 underline underline-offset-2 hover:text-ink">
            See substitutes
          </Link>
        </Card>
      </div>
      <DrugReferenceCard key={id} id={id} />
      <History id={id} />
    </div>
  );
}

/** Asked for only when someone wants it: the text comes from an outside source. */
function DrugReferenceCard({ id }: { id: string }) {
  const [shown, setShown] = useState(false);
  return (
    <Card className="flex flex-col gap-2">
      <h2 className="text-[13.5px] font-medium text-ink">Drug reference</h2>
      {shown ? <DrugReference itemId={id} /> : (
        <>
          <p className="text-[13px] text-ink-3">Dosage, warnings and interactions of each salt, from the US drug label.</p>
          <Button variant="outline" size="sm" className="self-start" onClick={() => setShown(true)} data-testid="item-drug-reference">Show drug reference</Button>
        </>
      )}
    </Card>
  );
}

/** Shown only when the medicine is discontinued: since when, why and what replaces it. It stays in use meanwhile. */
function DiscontinuedNotice({ item }: { item: ItemDetail }) {
  return (
    <div data-testid="item-discontinued-notice">
    <Callout tone="warning">
      <span className="font-medium">Discontinued on {item.discontinuedAt ? formatDate(item.discontinuedAt) : ""}.</span> {item.discontinuedReason}
      {item.replacement?.id && (
        <>
          {" "}Use instead:{" "}
          <Link href={itemHref(item.replacement.id)} className="underline underline-offset-2">
            {item.replacement.name}
          </Link>
          .
        </>
      )}{" "}
      <Link href="/masters/items/discontinued/" className="underline underline-offset-2">
        See all discontinued medicines
      </Link>
    </Callout>
    </div>
  );
}

function Fact({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <div className="min-w-0">
      <dt className="text-[12px] text-ink-3">{label}</dt>
      <dd className="mt-0.5 break-words text-[13.5px] text-ink">{children || <span className="text-ink-4">—</span>}</dd>
    </div>
  );
}

function Profile({ item }: { item: ItemDetail }) {
  const schedule = scheduleBadge(item);
  return (
    <Card className="flex flex-col gap-4">
      <div className="flex flex-wrap items-center gap-2">
        <Badge tint={schedule.tint}>{schedule.label}</Badge>
        {item.rxRequired && <Badge tint="blue">Rx</Badge>}
        {item.mergedIntoId ? <Badge tint="slate">Merged</Badge> : !item.active && <Badge tint="slate">Inactive</Badge>}
        {item.source === "DRUGDB" && <span className="text-[12.5px] text-ink-3">Filled from DrugDB.</span>}
      </div>
      <dl className="grid gap-x-6 gap-y-4 sm:grid-cols-2 lg:grid-cols-3">
        <Fact label="Print name">{item.printName}</Fact>
        <Fact label="Code">{item.code && <span className="font-mono">{item.code}</span>}</Fact>
        <Fact label="Brand">{item.brand}</Fact>
        <Fact label="Generic name">{item.genericName}</Fact>
        <Fact label="Manufacturer">{item.manufacturerName}</Fact>
        <Fact label="Marketed by">{item.marketedBy}</Fact>
        <Fact label="Dosage form">{item.dosageForm}</Fact>
        <Fact label="Pack">{packText(item)}</Fact>
        <Fact label="HSN code">{item.hsnCode && <span className="font-mono">{item.hsnCode}</span>}</Fact>
        <Fact label="Prescription required">{item.rxRequired == null ? "Not set yet" : item.rxRequired ? "Yes" : "No"}</Fact>
        <Fact label="Composition">{item.composition}</Fact>
        <Fact label="Added">{item.createdAt ? formatDate(item.createdAt) : ""}</Fact>
        <Fact label="Last changed">{item.updatedAt ? formatDate(item.updatedAt) : ""}</Fact>
      </dl>
    </Card>
  );
}

function Section({ title, empty }: { title: string; empty: string }) {
  return (
    <Card className="flex flex-col gap-2">
      <h2 className="text-[13.5px] font-medium text-ink">{title}</h2>
      <p className="text-[13px] text-ink-3">{empty}</p>
    </Card>
  );
}

function History({ id }: { id: string }) {
  const history = useItemHistory(id);
  return (
    <section className="flex flex-col gap-2" aria-labelledby="item-history-title">
      <div className="flex items-baseline justify-between gap-3">
        <h2 id="item-history-title" className="text-[13.5px] font-medium text-ink">
          History
        </h2>
        <Link href={itemHistoryHref(id)} data-testid="item-history-link" className="text-[12.5px] text-ink-2 underline-offset-2 hover:text-ink hover:underline">
          See all history
        </Link>
      </div>
      {history.isError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void history.refetch()}>
              Try again
            </Button>
          }
        >
          {problemMessage(history.error, "Couldn't load the history.")}
        </Callout>
      ) : history.isPending ? (
        <Skeleton className="h-24" />
      ) : history.data.length === 0 ? (
        <EmptyState title="No changes recorded yet." />
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="item-history">
          {history.data.map((e) => (
            <li key={e.id} className="flex flex-col gap-1 px-4 py-3">
              <p className="text-[13px] text-ink">
                <span className="font-medium">{e.actionLabel}</span> · {e.userName ?? "System"} · <span className="tabular-nums text-ink-3">{e.at ? formatDate(e.at) : ""}</span>
              </p>
              <ul className="flex flex-col gap-0.5 text-[12.5px] text-ink-2">
                {changeLines(e.before, e.after).map((c) => (
                  <li key={c.field}>
                    {c.field}: <span className="text-ink-3">{c.from}</span> → {c.to}
                  </li>
                ))}
              </ul>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
