"use client";

import { useState } from "react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { Badge, Button, Callout, Card, EmptyState, Field, Input, Skeleton, formatDate } from "@marunthagam/ui";
import { shortBookForm, type ShortBookForm } from "@marunthagam/validation";
import { searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useAddShortBook, useCloseShortBook, useMedicineSearch, useShortBook } from "../reorderQueries";
import { SearchPicker } from "./SearchPicker";

const API_FIELDS = {
  PURCHASE_SHORTBOOK_ITEM_UNKNOWN: "itemId",
  PURCHASE_SHORTBOOK_EXISTS: "itemId",
  PURCHASE_SHORTBOOK_QTY_INVALID: "qty",
  PURCHASE_SHORTBOOK_NOTE_INVALID: "note",
} as const;

function AddForm({ branchId }: { branchId: string }) {
  const [text, setText] = useState("");
  const [chosen, setChosen] = useState<string | null>(null);
  const [formError, setFormError] = useState<string | null>(null);
  const q = searchTerm(useDebouncedValue(text));
  const found = useMedicineSearch(q);
  const add = useAddShortBook();
  const form = useForm<ShortBookForm>({ resolver: zodResolver(shortBookForm), defaultValues: { itemId: "", qty: "", note: "" } });
  const { errors, isSubmitting } = form.formState;

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await add.mutateAsync({ branchId, itemId: v.itemId, qty: v.qty || undefined, note: v.note || undefined });
      form.reset();
      setChosen(null);
      setText("");
    } catch (e) {
      setFormError(applyApiError(e, form.setError, API_FIELDS));
    }
  });

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3" data-testid="short-book-form">
      {formError && <Callout tone="critical">{formError}</Callout>}
      {chosen ? (
        <div className="flex flex-wrap items-center gap-2">
          <span className="text-[13.5px] font-medium text-ink" data-testid="short-book-chosen">{chosen}</span>
          <Button type="button" variant="ghost" size="sm" onClick={() => { setChosen(null); form.setValue("itemId", ""); }}>
            Change
          </Button>
        </div>
      ) : (
        <SearchPicker
          label="Medicine"
          placeholder="Search by name, code or barcode"
          testId="short-book-picker"
          text={text}
          onTextChange={setText}
          hits={q ? found.data?.items?.map((i) => ({ id: i.id ?? "", title: i.name ?? "", code: i.code, detail: i.manufacturerName })) : undefined}
          searching={found.isFetching}
          active={Boolean(q)}
          error={found.isError ? problemMessage(found.error, "Couldn't search the medicines.") : null}
          emptyText="No active medicine matches." emptyAdd="medicine"
          fieldError={errors.itemId?.message}
          onPick={(id) => {
            const item = found.data?.items?.find((i) => i.id === id);
            setChosen(item?.name ?? "");
            form.setValue("itemId", id, { shouldValidate: true });
          }}
        />
      )}
      <div className="grid gap-3 sm:grid-cols-[10rem_minmax(0,1fr)]">
        <Field label="Quantity" hint="Optional." error={errors.qty?.message}>
          <Input inputMode="decimal" className="font-mono" data-testid="short-book-qty" {...form.register("qty")} />
        </Field>
        <Field label="Note" hint="Optional, for example: asked twice today." error={errors.note?.message}>
          <Input maxLength={220} data-testid="short-book-note" {...form.register("note")} />
        </Field>
      </div>
      <Button type="submit" size="sm" className="self-start" loading={isSubmitting} data-testid="short-book-add">
        Add to short book
      </Button>
    </form>
  );
}

/** The short book (MKT-01): medicines noted as out or running low, until they are ordered or closed. */
export function ShortBookPanel({ branchId, canManage }: { branchId: string; canManage: boolean }) {
  const book = useShortBook(branchId, true);
  const close = useCloseShortBook();
  const list = book.data?.items ?? [];

  return (
    <div className="flex flex-col gap-4">
      {canManage && (
        <Card>
          <AddForm branchId={branchId} />
        </Card>
      )}
      {close.isError && <Callout tone="critical">{problemMessage(close.error, "Couldn't close the entry.")}</Callout>}
      {book.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void book.refetch()}>Try again</Button>}>
          {problemMessage(book.error, "Couldn't load the short book.")}
        </Callout>
      ) : book.isPending ? (
        <Skeleton className="h-32" />
      ) : list.length === 0 ? (
        <EmptyState title="The short book is empty." />
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="short-book-list">
          {list.map((e) => (
            <li key={e.id} className="flex flex-wrap items-center gap-x-4 gap-y-2 px-4 py-3" data-testid="short-book-row">
              <span className="min-w-0 flex-1 basis-48">
                <span className="block break-words text-[13.5px] font-medium text-ink">
                  {e.itemName} {e.itemCode && <span className="font-mono text-[12px] font-normal text-ink-4">{e.itemCode}</span>}
                </span>
                <span className="block text-[12.5px] text-ink-3">{[formatDate(e.createdAt ?? ""), e.note].filter(Boolean).join(" · ")}</span>
              </span>
              {e.qty && <Badge tint="slate">{`Qty ${e.qty}`}</Badge>}
              {canManage && (
                <Button variant="outline" size="sm" loading={close.isPending && close.variables?.id === e.id} onClick={() => close.mutate({ id: e.id ?? "", version: e.version ?? 0, outcome: "CLOSED" })} aria-label={`Close ${e.itemName}`}>
                  Close
                </Button>
              )}
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
