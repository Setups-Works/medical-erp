"use client";

import Link from "next/link";
import { useRef, useState } from "react";
import { toast } from "sonner";
import type { Bundle } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, DataList, ListPage, Pagination, SearchInput, Segmented, type DataColumn } from "@marunthagam/ui";
import { FormSheet } from "@/components/FormSheet";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { BUNDLE_EMPTY, BUNDLE_MANAGE, BUNDLE_NOT_BUILT, BUNDLE_RULES, BUNDLE_VIEW, componentSummary, isForbidden, unusableCount } from "../bundles";
import { BUNDLE_PAGE_SIZE, useBundleOptions, useBundles } from "../bundleQueries";
import { MIN_SEARCH, searchTerm } from "../utils";
import { BundleDetails } from "./BundleDetails";
import { BundleForm } from "./BundleForm";

type Status = "ACTIVE" | "INACTIVE";
/** Until the server's limits arrive the form isn't shown, so these are never used to validate anything. */
type Panel = { mode: "new" } | { mode: "view" | "edit"; bundle: Bundle } | null;

/**
 * Bundles / kits (/masters/items/bundles, CAT-26): one sellable line made of component medicines. Search (name, code, barcode
 * or a component's name; "/" focuses, Esc clears), Active / Inactive tabs with counts, server paging. A row opens the details
 * drawer; with catalog.bundle.manage the page adds New bundle, Edit and Make inactive / active. The master only: the page says
 * that selling a bundle and taking stock from its components needs billing, which is not built.
 */
export function BundlesScreen() {
  const permissions = usePermissions();
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [status, setStatus] = useState<Status>("ACTIVE");
  const [page, setPage] = useState(0);
  const [panel, setPanel] = useState<Panel>(null);
  // The drawer opens from code, not a trigger: give focus back to whatever opened it.
  const opener = useRef<HTMLElement | null>(null);
  const open = (next: Panel) => {
    opener.current = document.activeElement instanceof HTMLElement ? document.activeElement : null;
    setPanel(next);
  };
  const close = () => {
    setPanel(null);
    requestAnimationFrame(() => opener.current?.isConnected && opener.current.focus());
  };

  const allowed = permissions.has(BUNDLE_VIEW);
  const denied = !permissions.isPending && !permissions.isError && !allowed;
  const canManage = permissions.has(BUNDLE_MANAGE);
  const bundles = useBundles({ q, active: status === "ACTIVE" }, page, allowed);
  const options = useBundleOptions(allowed);
  const counts = bundles.data?.counts;
  const reset = <T,>(set: (v: T) => void) => (v: T) => {
    set(v);
    setPage(0);
  };

  const eyebrow = (
    <Link href="/masters/items/" className="hover:text-ink">
      Medicines
    </Link>
  );
  const header = { eyebrow, title: "Bundles / kits", description: "Kits made of component medicines." };

  if (denied) {
    return (
      <ListPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see bundles. Ask the business owner if you need it.</Callout>
      </ListPage>
    );
  }

  const rows = bundles.data?.items ?? [];
  const tooShort = search.trim().length > 0 && search.trim().length < MIN_SEARCH;
  const filtered = Boolean(q);
  const noneAtAll = !filtered && counts !== undefined && (counts.active ?? 0) + (counts.inactive ?? 0) === 0;
  const label = (name: string, n: number | undefined) => (n === undefined ? name : `${name} (${n})`);

  const list = bundles.isError ? (
    <Callout
      tone="critical"
      action={
        <Button variant="outline" size="sm" onClick={() => void bundles.refetch()}>
          Try again
        </Button>
      }
    >
      {isForbidden(bundles.error) ? "You don’t have permission to see bundles." : problemMessage(bundles.error, "Couldn't load the bundles.")}
    </Callout>
  ) : (
    <DataList
      items={rows}
      getKey={(b) => b.id ?? ""}
      columns={columns()}
      stacked={stacked}
      onSelect={(b) => open({ mode: "view", bundle: b })}
      loading={bundles.isPending}
      emptyTitle={
        noneAtAll ? (
          <>
            <span>{BUNDLE_EMPTY}</span>
            {canManage && (
              <Button size="sm" onClick={() => open({ mode: "new" })}>
                New bundle
              </Button>
            )}
          </>
        ) : filtered ? (
          "No bundle matches."
        ) : status === "ACTIVE" ? (
          "No active bundles."
        ) : (
          "No inactive bundles."
        )
      }
      data-testid="bundle-list"
    />
  );

  return (
    <>
      <ListPage
        {...header}
        actions={canManage && allowed ? <Button onClick={() => open({ mode: "new" })} data-testid="new-bundle">New bundle</Button> : undefined}
        toolbar={
          <>
            <SearchInput value={search} onChange={reset(setSearch)} placeholder="Search name, code or medicine" label="Search bundles" data-testid="bundle-search" className="sm:w-[380px]" />
            <Segmented
              aria-label="Status"
              value={status}
              onValueChange={(v) => reset(setStatus)(v as Status)}
              options={[
                { value: "ACTIVE", label: label("Active", counts?.active) },
                { value: "INACTIVE", label: label("Inactive", counts?.inactive) },
              ]}
            />
          </>
        }
        hint={tooShort ? `Type at least ${MIN_SEARCH} letters to search.` : undefined}
        footer={
          !bundles.isError && (
            <Pagination page={page} size={BUNDLE_PAGE_SIZE} totalItems={bundles.data?.totalItems ?? 0} totalPages={bundles.data?.totalPages ?? 0} onPageChange={setPage} busy={bundles.isFetching} noun="bundles" />
          )
        }
      >
        <Callout tone="info" data-testid="bundle-not-built">
          {BUNDLE_NOT_BUILT}
        </Callout>
        {list}
      </ListPage>

      <Card className="mt-6 flex flex-col gap-2" data-testid="bundle-rules">
        <h2 className="text-[13.5px] font-medium text-ink">How this works</h2>
        <ul className="list-disc pl-5 text-[13px] text-ink-2">
          {BUNDLE_RULES.map((r) => (
            <li key={r}>{r}</li>
          ))}
        </ul>
        <p className="text-[13px] text-ink-3">These rules are waiting for the business analyst to confirm them.</p>
      </Card>

      <FormSheet open={panel !== null} title={panel?.mode === "new" ? "New bundle" : panel?.mode === "edit" ? "Edit bundle" : "Bundle details"} onClose={close}>
        {panel?.mode === "view" && (
          <BundleDetails bundle={panel.bundle} canManage={canManage} onEdit={() => setPanel({ mode: "edit", bundle: panel.bundle })} onChanged={(saved) => setPanel({ mode: "view", bundle: saved })} />
        )}
        {(panel?.mode === "new" || panel?.mode === "edit") &&
          (options.data ? (
            <BundleForm
              bundle={panel.mode === "edit" ? panel.bundle : undefined}
              limits={{ minComponents: options.data.minComponents ?? 2, maxComponents: options.data.maxComponents ?? 20 }}
              onCancel={() => (panel.mode === "edit" ? setPanel({ mode: "view", bundle: panel.bundle }) : close())}
              onDone={(saved) => {
                toast.success(panel.mode === "new" ? `${saved.name} added.` : `${saved.name} saved.`);
                setPanel({ mode: "view", bundle: saved });
              }}
            />
          ) : options.isError ? (
            <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void options.refetch()}>Try again</Button>}>
              {problemMessage(options.error, "Couldn't load the bundle limits.")}
            </Callout>
          ) : (
            <p className="text-[13px] text-ink-3" aria-busy="true">Loading…</p>
          ))}
      </FormSheet>
    </>
  );
}

function columns(): DataColumn<Bundle>[] {
  return [
    {
      id: "name",
      header: "Bundle",
      track: "minmax(0,1.4fr)",
      cell: (b) => (
        <span className="flex min-w-0 flex-wrap items-center gap-x-2">
          <span className={`truncate text-[13.5px] font-medium ${b.active ? "text-ink" : "text-ink-3"}`}>{b.name}</span>
          {b.code && <span className="font-mono text-[12px] text-ink-4">{b.code}</span>}
          {!b.active && <Badge tint="slate">Inactive</Badge>}
        </span>
      ),
    },
    {
      id: "components",
      header: "Medicines",
      track: "minmax(0,2.4fr)",
      className: "text-[13px] text-ink-2",
      cell: (b) => <ComponentsText bundle={b} />,
    },
    { id: "count", header: "Count", track: "72px", className: "text-right tabular-nums text-ink-2", cell: (b) => b.components?.length ?? 0 },
  ];
}

function stacked(b: Bundle) {
  return (
    <>
      <span className="flex min-w-0 flex-wrap items-center gap-x-2">
        <span className={`text-[13.5px] font-medium break-words ${b.active ? "text-ink" : "text-ink-3"}`}>{b.name}</span>
        {b.code && <span className="font-mono text-[12px] text-ink-4">{b.code}</span>}
        {!b.active && <Badge tint="slate">Inactive</Badge>}
      </span>
      <span className="text-[12.5px] break-words text-ink-3">
        <ComponentsText bundle={b} />
      </span>
    </>
  );
}

function ComponentsText({ bundle }: { bundle: Bundle }) {
  const components = bundle.components ?? [];
  const broken = unusableCount(components);
  return (
    <span className="block min-w-0 break-words">
      {componentSummary(components)}
      {broken > 0 && bundle.active && <span className="ml-2 text-warning">{broken === 1 ? "1 medicine needs attention" : `${broken} medicines need attention`}</span>}
    </span>
  );
}
