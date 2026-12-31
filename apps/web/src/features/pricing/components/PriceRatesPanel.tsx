"use client";

import { useState } from "react";
import { Button, Callout, Card, Field, Input, Pagination, SearchInput, Skeleton, formatMoney } from "@marunthagam/ui";
import { priceRateForm } from "@marunthagam/validation";
import type { PriceList, PriceRate } from "@marunthagam/api-client";
import { useItemPick } from "@/features/catalog/queries";
import { searchTerm } from "@/features/catalog/utils";
import { SearchPicker } from "@/features/purchase/components/SearchPicker";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { problemMessage } from "@/lib/problem";
import { PRICE_RATE_PAGE_SIZE, usePriceRates, useRemovePriceRate, useSetPriceRate } from "../priceListQueries";

/** The medicines and rates of one price list: search, add or change a rate, remove. Rates are before GST. */
export function PriceRatesPanel({ list, canManage }: { list: PriceList; canManage: boolean }) {
  const id = list.id ?? "";
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [page, setPage] = useState(0);
  const rates = usePriceRates(id, q, page);
  const set = useSetPriceRate(id);
  const remove = useRemovePriceRate(id);
  const [itemText, setItemText] = useState("");
  const itemQ = searchTerm(useDebouncedValue(itemText));
  const hits = useItemPick(itemQ);
  const [item, setItem] = useState<{ id: string; name: string } | null>(null);
  const [rate, setRate] = useState("");
  const [rateError, setRateError] = useState<string>();
  const [error, setError] = useState<string>();
  const rows = rates.data?.items ?? [];

  const pick = (row: { id: string; name: string }, current = "") => {
    setItem(row);
    setRate(current);
    setRateError(undefined);
    setError(undefined);
  };
  const save = async () => {
    if (!item) return;
    const parsed = priceRateForm.safeParse({ rate });
    if (!parsed.success) return setRateError(parsed.error.issues[0]?.message);
    try {
      await set.mutateAsync({ itemId: item.id, rate: parsed.data.rate });
      setItem(null);
      setItemText("");
    } catch (e) {
      setError(problemMessage(e, "Couldn't save the rate. Try again."));
    }
  };
  const drop = async (r: PriceRate) => {
    setError(undefined);
    try {
      await remove.mutateAsync(r.itemId ?? "");
    } catch (e) {
      setError(problemMessage(e, "Couldn't remove the rate. Try again."));
    }
  };

  return (
    <Card className="flex flex-col gap-3" data-testid="price-rates">
      <h2 className="text-[13.5px] font-medium text-ink">Rates on {list.name}</h2>
      {canManage && (
        <div className="flex flex-col gap-2">
          {item ? (
            <form
              className="flex flex-wrap items-end gap-2"
              noValidate
              onSubmit={(e) => {
                e.preventDefault();
                void save();
              }}
            >
              <Field label={`Rate of ${item.name}`} error={rateError} hint="Before GST." className="w-full max-w-[260px]">
                <Input autoFocus inputMode="decimal" className="font-mono" value={rate} onChange={(e) => setRate(e.target.value)} data-testid="price-rate" />
              </Field>
              <Button type="submit" size="sm" loading={set.isPending} data-testid="price-rate-save">
                Save rate
              </Button>
              <Button type="button" variant="ghost" size="sm" onClick={() => setItem(null)}>
                Cancel
              </Button>
            </form>
          ) : (
            <SearchPicker
              label="Add a medicine"
              hint="Search by name, salt or code."
              placeholder="Search a medicine"
              testId="price-item-picker"
              text={itemText}
              onTextChange={setItemText}
              hits={itemQ ? hits.data?.items?.map((i) => ({ id: i.id ?? "", title: i.name ?? "", code: i.code })) : undefined}
              searching={hits.isFetching}
              active={Boolean(itemQ)}
              error={hits.isError ? problemMessage(hits.error, "Couldn't search the medicines.") : null}
              emptyText="No active medicine matches." emptyAdd="medicine"
              onPick={(itemId) => pick({ id: itemId, name: hits.data?.items?.find((i) => i.id === itemId)?.name ?? "this medicine" })}
            />
          )}
        </div>
      )}
      {error && <Callout tone="critical">{error}</Callout>}
      <SearchInput value={search} onChange={(v) => { setSearch(v); setPage(0); }} placeholder="Search this list" label="Search this price list" data-testid="price-rate-search" />
      {rates.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void rates.refetch()}>Try again</Button>}>
          {problemMessage(rates.error, "Couldn't load the rates.")}
        </Callout>
      ) : rates.isPending ? (
        <Skeleton className="h-24" />
      ) : rows.length === 0 ? (
        <p className="text-[13.5px] text-ink-3">{q ? "No medicine on this list matches." : "No rates on this list yet."}</p>
      ) : (
        <>
          <ul className="divide-y divide-line">
            {rows.map((r) => (
              <li key={r.itemId} className="flex flex-wrap items-center gap-x-4 gap-y-1 py-2 text-[13.5px]" data-testid="price-rate-row">
                <span className="min-w-0 flex-1 truncate text-ink">{r.itemName}</span>
                <span className="font-mono tabular-nums text-ink">{formatMoney(r.rate)}</span>
                {canManage && (
                  <span className="flex gap-1">
                    <Button variant="ghost" size="sm" onClick={() => pick({ id: r.itemId ?? "", name: r.itemName ?? "" }, r.rate ?? "")} aria-label={`Change the rate of ${r.itemName}`}>
                      Change
                    </Button>
                    <Button variant="ghost" size="sm" onClick={() => void drop(r)} aria-label={`Remove ${r.itemName}`}>
                      Remove
                    </Button>
                  </span>
                )}
              </li>
            ))}
          </ul>
          <Pagination page={page} size={PRICE_RATE_PAGE_SIZE} totalItems={rates.data.totalItems ?? 0} totalPages={rates.data.totalPages ?? 0} onPageChange={setPage} busy={rates.isFetching} noun="medicines" />
        </>
      )}
    </Card>
  );
}
