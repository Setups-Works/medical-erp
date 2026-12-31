"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useEffect, useState } from "react";
import { useForm } from "react-hook-form";
import { isApiError, type InboxBill } from "@marunthagam/api-client";
import { Button, Callout, DatePicker, Field, Input, Sheet, isoDateInZone } from "@marunthagam/ui";
import { inboxReviewForm, type InboxReviewForm } from "@marunthagam/validation";
import { searchTerm } from "@/features/catalog/utils";
import { useSuppliers } from "@/features/party/queries";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { problemMessage } from "@/lib/problem";
import { useReviewInboxBill } from "../inboxQueries";
import { SearchPicker } from "./SearchPicker";

/** Says who sent a waiting bill, and its number and date where the file doesn't, then tries to draft it. Esc closes. */
export function InboxReviewSheet({ bill, onClose }: { bill: InboxBill | null; onClose: () => void }) {
  const review = useReviewInboxBill();
  const [supplierText, setSupplierText] = useState("");
  const [supplierName, setSupplierName] = useState("");
  const [result, setResult] = useState<string | null>(null);
  const hits = useSuppliers({ q: searchTerm(useDebouncedValue(supplierText)), active: true }, 0);
  const form = useForm<InboxReviewForm>({ resolver: zodResolver(inboxReviewForm), defaultValues: { supplierId: "", invoiceNo: "", invoiceDate: "" } });
  const { errors, isSubmitting } = form.formState;

  useEffect(() => {
    if (!bill) return;
    setResult(null);
    setSupplierText("");
    setSupplierName(bill.supplierName ?? "");
    form.reset({ supplierId: bill.supplierId ?? "", invoiceNo: bill.invoiceNo ?? "", invoiceDate: bill.invoiceDate ?? "" });
  }, [bill, form]);

  // The version changes with every try, so the sheet keeps the latest.
  const [version, setVersion] = useState(0);
  useEffect(() => setVersion(bill?.version ?? 0), [bill]);

  const onSubmit = form.handleSubmit(async (v) => {
    if (!bill?.id) return;
    setResult(null);
    try {
      const after = await review.mutateAsync({ id: bill.id, version, body: { supplierId: v.supplierId, invoiceNo: v.invoiceNo || undefined, invoiceDate: v.invoiceDate || undefined } });
      if (after.status === "DRAFTED") return onClose();
      setVersion(after.version ?? version);
      setResult((after.reasons ?? []).join(" "));
    } catch (e) {
      setResult(isApiError(e) && e.code === "COMMON_VERSION_CONFLICT" ? "Someone else changed this bill. Close this and look again." : problemMessage(e, "Couldn't make the draft."));
    }
  });

  return (
    <Sheet open={bill !== null} onOpenChange={(o) => !o && !isSubmitting && onClose()} title="Review bill" description={bill ? `${bill.fileName ?? "No file"} from ${bill.sender}` : ""}>
      <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3" data-testid="inbox-review">
        {result && <Callout tone="warning">{result}</Callout>}
        {supplierName ? (
          <div className="flex flex-wrap items-center gap-2">
            <span className="text-[12.5px] text-ink-3">Supplier</span>
            <span className="text-[13.5px] font-medium text-ink">{supplierName}</span>
            <Button type="button" variant="ghost" size="sm" onClick={() => { setSupplierName(""); form.setValue("supplierId", ""); }}>Change</Button>
          </div>
        ) : (
          <SearchPicker
            label="Supplier"
            hint="Remembered for this sender's next bill."
            placeholder="Search a supplier"
            testId="inbox-supplier"
            text={supplierText}
            onTextChange={setSupplierText}
            hits={hits.data?.items?.map((s) => ({ id: s.id ?? "", title: s.name ?? "", code: s.code, detail: s.gstin }))}
            searching={hits.isFetching}
            active
            emptyText="No supplier matches." emptyAdd="supplier"
            error={errors.supplierId?.message ?? (hits.isError ? problemMessage(hits.error, "Couldn't search the suppliers.") : null)}
            onPick={(id) => {
              setSupplierName(hits.data?.items?.find((s) => s.id === id)?.name ?? "");
              form.setValue("supplierId", id, { shouldValidate: true });
            }}
          />
        )}
        <Field label="Supplier's invoice number" hint="Leave empty if the file has it." error={errors.invoiceNo?.message} optional>
          <Input autoComplete="off" maxLength={40} {...form.register("invoiceNo")} />
        </Field>
        <Field label="Invoice date" hint="Leave empty if the file has it." error={errors.invoiceDate?.message} optional>
          <DatePicker value={form.watch("invoiceDate")} onChange={(v) => form.setValue("invoiceDate", v, { shouldValidate: true })} max={isoDateInZone("Asia/Kolkata")} />
        </Field>
        <div className="flex justify-end gap-2 pt-1">
          <Button type="button" variant="outline" onClick={onClose} disabled={isSubmitting}>Cancel</Button>
          <Button type="submit" loading={isSubmitting} data-testid="inbox-draft">Make draft</Button>
        </div>
      </form>
    </Sheet>
  );
}
