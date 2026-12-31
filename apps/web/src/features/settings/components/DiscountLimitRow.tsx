"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { useForm } from "react-hook-form";
import { toast } from "sonner";
import { isApiError, type RoleDiscountLimit } from "@marunthagam/api-client";
import { Button, Input } from "@marunthagam/ui";
import { discountLimitForm, type DiscountLimitForm, type DiscountLimitValues } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { useSetDiscountLimit } from "../queries";
import { LIMIT_CONFLICT_MESSAGE, limitChanged, limitToField } from "../utils";

/** One role's limit: an input and its own Save (each row has its own version). Read-only shows the value in words. */
export function DiscountLimitRow({ row, canManage, onReload }: { row: RoleDiscountLimit; canManage: boolean; onReload: () => void }) {
  const set = useSetDiscountLimit();
  const [message, setMessage] = useState<string | null>(null);
  const [conflict, setConflict] = useState(false);
  const form = useForm<DiscountLimitForm, unknown, DiscountLimitValues>({ resolver: zodResolver(discountLimitForm), defaultValues: { maxDiscountPct: limitToField(row.maxDiscountPct) } });
  const typed = form.watch("maxDiscountPct");
  const changed = limitChanged(row.maxDiscountPct, typed ?? "");
  const error = form.formState.errors.maxDiscountPct?.message ?? message;
  const code = row.roleCode ?? "";

  const onSubmit = form.handleSubmit(async (v) => {
    setMessage(null);
    setConflict(false);
    try {
      const saved = await set.mutateAsync({ code, pct: v.maxDiscountPct === null ? null : Number(v.maxDiscountPct), version: row.version ?? 0 });
      form.reset({ maxDiscountPct: limitToField(saved.maxDiscountPct) });
      toast.success(`Discount limit saved for ${row.roleLabel}.`);
    } catch (e) {
      if (isApiError(e) && e.code === "COMMON_VERSION_CONFLICT") {
        setConflict(true);
        return;
      }
      setMessage(applyApiError(e, form.setError));
    }
  });

  return (
    <li className="flex flex-col gap-1 py-3 first:pt-0 last:pb-0" data-testid={`discount-limit-${code}`}>
      <form onSubmit={onSubmit} noValidate className="flex flex-wrap items-center gap-x-3 gap-y-2">
        <span className="min-w-0 flex-1 basis-full text-[13.5px] text-ink sm:basis-40">{row.roleLabel}</span>
        {canManage ? (
          <>
            <Input
              type="text"
              inputMode="decimal"
              autoComplete="off"
              placeholder="No limit"
              aria-label={`Maximum discount for ${row.roleLabel}, percent`}
              aria-invalid={error ? true : undefined}
              className="w-32 font-mono"
              {...form.register("maxDiscountPct")}
            />
            <span aria-hidden className="-ml-1 text-[13px] text-ink-3">%</span>
            <Button type="submit" size="sm" variant="outline" loading={form.formState.isSubmitting} disabled={!changed}>
              Save
            </Button>
          </>
        ) : (
          <span className="font-mono text-[13.5px] text-ink-2" data-testid={`discount-limit-value-${code}`}>
            {row.maxDiscountPct == null ? "No limit" : `${row.maxDiscountPct}%`}
          </span>
        )}
      </form>
      {error && (
        <p className="text-[12.5px] text-critical" role="alert">
          {error}
        </p>
      )}
      {conflict && (
        <p className="flex flex-wrap items-center gap-2 text-[12.5px] text-warning" role="status">
          {LIMIT_CONFLICT_MESSAGE}
          <Button size="sm" variant="ghost" onClick={onReload}>
            Reload
          </Button>
        </p>
      )}
    </li>
  );
}
