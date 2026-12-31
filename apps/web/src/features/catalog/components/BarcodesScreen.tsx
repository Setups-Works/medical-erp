"use client";

import Link from "next/link";
import { useEffect, useRef, useState } from "react";
import { isApiError, type BarcodeView, type ItemSummary } from "@marunthagam/api-client";
import { Badge, Button, Callout, ConfirmDialog, EmptyState, Icon, Input, Kbd, PageHeader, Pagination, Select, Skeleton, Tabs, TabsContent, TabsList, TabsTrigger } from "@marunthagam/ui";
import { barcodeProblem } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { BARCODE_PAGE_SIZE, useAddBarcode, useBarcodeKinds, useBarcodes, useGenerateBarcode, useLookupBarcode, useRemoveBarcode } from "../addQueries";
import { NOTHING } from "../addUtils";
import { MIN_SEARCH, itemHref, searchTerm } from "../utils";
import { MedicinePicker } from "./MedicinePicker";
import { PrintLabelsPanel } from "./PrintLabelsPanel";

/**
 * Barcode management (/masters/barcodes, CAT-04): every barcode of the business with its medicine. Search by code or
 * medicine ("/" focuses), filter by kind, scan a code to see which medicine has it. With catalog.item.manage: add a
 * barcode to a medicine (typed or scanned, checked against GS1), make an own-label EAN-13, remove one. With
 * catalog.barcode.print a second tab prints barcode labels for loose and repacked medicines (INV-15). The API checks every call.
 */
export function BarcodesScreen() {
  const permissions = usePermissions();
  const canManage = permissions.has("catalog.item.manage");
  const canPrint = permissions.has("catalog.barcode.print");
  const [tab, setTab] = useState<"list" | "labels">("list");
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [kind, setKind] = useState(NOTHING);
  const [page, setPage] = useState(0);
  const [adding, setAdding] = useState(false);
  const [removing, setRemoving] = useState<BarcodeView | null>(null);
  const searchRef = useRef<HTMLInputElement>(null);
  const kinds = useBarcodeKinds();
  const list = useBarcodes({ q, kind: kind === NOTHING ? undefined : kind }, page);
  const remove = useRemoveBarcode();
  const [removeError, setRemoveError] = useState<string | null>(null);

  useEffect(() => setPage(0), [q, kind]);
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      const typing = e.target instanceof HTMLElement && e.target.closest("input, textarea, select, [contenteditable]");
      if (e.key === "/" && !typing) {
        e.preventDefault();
        searchRef.current?.focus();
      }
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, []);

  const header = (
    <PageHeader
      eyebrow="Masters"
      title="Barcodes"
      description="The barcodes on your medicines. A barcode belongs to one medicine, so a scan finds one answer."
      className="mb-0"
      actions={canManage && <Button onClick={() => setAdding(true)} data-testid="add-barcode-open">Add barcode</Button>}
    />
  );

  if (permissions.isError || (!permissions.isPending && !permissions.has("catalog.item.view"))) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to see barcodes. Ask the business owner if you need it.</Callout>
      </div>
    );
  }

  const rows = list.data?.items ?? [];
  const tooShort = search.trim().length > 0 && search.trim().length < MIN_SEARCH;
  const filtered = Boolean(q) || kind !== NOTHING;

  const body = (
    <>
      <ScanLookup />
      <div className="flex flex-col gap-3">
        <div className="flex flex-col gap-2 sm:flex-row sm:items-center">
          <div className="relative flex items-center sm:w-[380px]">
            <Icon name="search" className="pointer-events-none absolute left-3 text-ink-3" />
            <Input ref={searchRef} type="search" value={search} onChange={(e) => setSearch(e.target.value)} onKeyDown={(e) => e.key === "Escape" && setSearch("")} placeholder="Search barcode or medicine" aria-label="Search barcodes (press /)" className="pr-9 pl-9" data-testid="barcode-search" />
            <Kbd className="pointer-events-none absolute right-2 hidden sm:inline-flex">/</Kbd>
          </div>
          <div className="sm:w-44">
            <Select value={kind} onValueChange={setKind} aria-label="Barcode type" options={[{ value: NOTHING, label: "All types" }, ...(kinds.data ?? []).map((k) => ({ value: k.code ?? "", label: k.label ?? "" }))]} />
          </div>
        </div>
        {tooShort && <p className="text-[12.5px] text-ink-3">Type at least {MIN_SEARCH} letters to search.</p>}
      </div>

      <FormSheet open={adding} title="Add barcode" onClose={() => setAdding(false)}>
        <AddBarcodePanel onDone={() => setAdding(false)} />
      </FormSheet>

      {list.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void list.refetch()}>Try again</Button>}>
          {problemMessage(list.error, "Couldn't load the barcodes.")}
        </Callout>
      ) : list.isPending ? (
        <Skeleton className="h-48" />
      ) : rows.length === 0 ? (
        <EmptyState title={filtered ? "No barcodes match." : "No barcodes yet."} action={!filtered && <p className="max-w-sm text-[12.5px] text-ink-3">Add barcodes here or while adding a medicine.</p>} />
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="barcode-list">
          {rows.map((b) => (
            <li key={b.id} className="flex flex-wrap items-center gap-x-4 gap-y-1 px-4 py-3" data-testid="barcode-row">
              <span className="w-40 font-mono text-[13px] font-medium text-ink">{b.code}</span>
              <Badge tint="slate">{b.kindLabel}</Badge>
              <Link href={itemHref(b.itemId ?? "")} className="min-w-0 text-[13.5px] text-ink hover:underline">
                {b.itemName}
                {b.itemCode && <span className="ml-2 font-mono text-[12px] text-ink-4">{b.itemCode}</span>}
              </Link>
              {!b.itemActive && <Badge tint="slate">Inactive</Badge>}
              {canManage && (
                <Button variant="ghost" size="sm" className="ml-auto" onClick={() => { setRemoveError(null); setRemoving(b); }} aria-label={`Remove barcode ${b.code}`}>
                  Remove
                </Button>
              )}
            </li>
          ))}
        </ul>
      )}
      <Pagination page={page} size={BARCODE_PAGE_SIZE} totalItems={list.data?.totalItems ?? 0} totalPages={list.data?.totalPages ?? 0} onPageChange={setPage} busy={list.isFetching} noun="barcodes" />

      <ConfirmDialog
        open={removing !== null}
        onOpenChange={(o) => !o && setRemoving(null)}
        title="Remove this barcode?"
        description={
          <>
            {removing?.code} will no longer find {removing?.itemName}. You can add it again later.
            {removeError && <span className="mt-2 block text-critical">{removeError}</span>}
          </>
        }
        confirmLabel="Remove"
        tone="destructive"
        pending={remove.isPending}
        onConfirm={() => {
          if (!removing) return;
          remove.mutate(
            { itemId: removing.itemId ?? "", barcodeId: removing.id ?? "" },
            { onSuccess: () => setRemoving(null), onError: (e) => setRemoveError(problemMessage(e, "Couldn't remove the barcode.")) },
          );
        }}
      />
    </>
  );

  return (
    <div className="flex flex-col gap-4">
      {header}
      {canPrint ? (
        <Tabs value={tab} onValueChange={(v) => setTab(v as "list" | "labels")}>
          <TabsList aria-label="Barcode tools">
            <TabsTrigger value="list">Barcodes</TabsTrigger>
            <TabsTrigger value="labels">Print labels</TabsTrigger>
          </TabsList>
          <TabsContent value="list" className="flex flex-col gap-4">{body}</TabsContent>
          <TabsContent value="labels"><PrintLabelsPanel /></TabsContent>
        </Tabs>
      ) : (
        <div className="flex flex-col gap-4">{body}</div>
      )}
    </div>
  );
}

/** Type or scan a code (a scanner ends with Enter) and see which medicine has it. */
function ScanLookup() {
  const [code, setCode] = useState("");
  const lookup = useLookupBarcode();
  const notFound = lookup.isError && isApiError(lookup.error) && lookup.error.status === 404;
  return (
    <div className="flex flex-col gap-2" data-testid="barcode-scan">
      <form
        className="flex gap-2"
        onSubmit={(e) => {
          e.preventDefault();
          if (code.trim()) lookup.mutate(code.trim());
        }}
      >
        <Input value={code} onChange={(e) => setCode(e.target.value)} placeholder="Scan a barcode to find its medicine" aria-label="Scan a barcode" autoComplete="off" className="font-mono sm:w-[380px]" data-testid="barcode-scan-input" />
        <Button type="submit" variant="outline" loading={lookup.isPending}>Find</Button>
      </form>
      {lookup.isSuccess && (
        <p className="text-[13.5px] text-ink" role="status" data-testid="barcode-scan-result">
          <span className="font-mono">{lookup.data.code}</span> is on{" "}
          <Link href={itemHref(lookup.data.itemId ?? "")} className="font-medium hover:underline">{lookup.data.itemName}</Link> ({lookup.data.kindLabel}).
        </p>
      )}
      {notFound && <p className="text-[13.5px] text-ink-3" role="status" data-testid="barcode-scan-none">No medicine has this barcode.</p>}
      {lookup.isError && !notFound && <p className="text-[12.5px] text-critical" role="alert">{problemMessage(lookup.error, "Couldn't look this barcode up.")}</p>}
    </div>
  );
}

/** Pick a medicine, then add a typed / scanned code or make an own-label one. */
function AddBarcodePanel({ onDone }: { onDone: () => void }) {
  const [item, setItem] = useState<ItemSummary | null>(null);
  const [code, setCode] = useState("");
  const [error, setError] = useState<string | null>(null);
  const add = useAddBarcode();
  const generate = useGenerateBarcode();
  const [made, setMade] = useState<string | null>(null);

  const fail = (e: unknown) => setError(problemMessage(e, "Couldn't save the barcode."));
  const submit = () => {
    setError(null);
    const problem = barcodeProblem(code);
    if (problem) return setError(problem);
    add.mutate({ itemId: item?.id ?? "", code: code.trim() }, { onSuccess: onDone, onError: fail });
  };

  return (
    <div className="flex flex-col gap-4" data-testid="add-barcode-panel">
      <MedicinePicker label="Medicine" hint="Find the medicine by name, salt or code." testId="barcode-item" chosen={item} otherId={undefined} onChoose={setItem} onClear={() => { setItem(null); setMade(null); }} />
      {item && (
        <>
          <form className="flex flex-col gap-2" onSubmit={(e) => { e.preventDefault(); submit(); }}>
            <label className="text-[13px] font-medium text-ink" htmlFor="new-barcode">Barcode</label>
            <Input id="new-barcode" autoFocus value={code} onChange={(e) => { setCode(e.target.value); setError(null); }} placeholder="Scan or type the barcode" autoComplete="off" className="font-mono" data-testid="new-barcode" />
            <div className="flex gap-2">
              <Button type="submit" loading={add.isPending} data-testid="new-barcode-save">Add barcode</Button>
              <Button type="button" variant="outline" loading={generate.isPending} onClick={() => { setError(null); generate.mutate(item.id ?? "", { onSuccess: (b) => setMade(b.code ?? ""), onError: fail }); }} data-testid="new-barcode-generate">
                Make own-label barcode
              </Button>
            </div>
          </form>
          {made && <Callout tone="success">Made barcode <span className="font-mono">{made}</span> for {item.name}. Print it on a label for loose or repacked stock.</Callout>}
        </>
      )}
      {error && <Callout tone="critical">{error}</Callout>}
      {made && <Button variant="outline" onClick={onDone}>Done</Button>}
    </div>
  );
}
