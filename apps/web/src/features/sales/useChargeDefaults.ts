"use client";

import { useEffect } from "react";
import type { UseFormReturn } from "react-hook-form";
import type { SalesInvoiceCreateValues } from "@marunthagam/validation";

/** The charge boxes come from the server's list after the form opened; an empty one is how the form starts, not a change. */
export function useChargeDefaults(form: UseFormReturn<SalesInvoiceCreateValues>, kinds: readonly { code?: string }[] | undefined) {
  useEffect(() => kinds?.forEach((k) => {
    const name = `charges.${k.code ?? ""}` as const;
    if (!form.getValues(name)) form.resetField(name, { defaultValue: "" });
  }), [form, kinds]);
}
