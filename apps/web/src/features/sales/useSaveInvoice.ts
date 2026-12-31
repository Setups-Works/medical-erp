"use client";

import { useRef } from "react";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { useCreateSalesInvoice, usePostSalesInvoice, type CreateSalesInvoiceBody } from "./queries";

/**
 * Saves the invoice being typed, and posts it when asked. Posting can be refused after the draft was saved (credit limit): the
 * next try takes that draft's place, so what is posted is always what is on screen and no second draft is left behind.
 */
export function useSaveInvoice(openedDraftId?: string) {
  const create = useCreateSalesInvoice();
  const post = usePostSalesInvoice();
  const key = useIdempotencyKey();
  const draft = useRef(openedDraftId);
  const tried = useRef("");
  const save = async (values: CreateSalesInvoiceBody, andPost: boolean): Promise<string> => {
    const body = { ...values, replacesDraftId: draft.current };
    // A retry of the same invoice keeps its key; a changed one is another request.
    const text = JSON.stringify(body);
    if (text !== tried.current) key.reset();
    tried.current = text;
    const saved = await create.mutateAsync({ idempotencyKey: key.get(), body });
    const id = saved.id ?? "";
    draft.current = id;
    tried.current = "";
    if (andPost) await post.mutateAsync({ id, version: 0 });
    return id;
  };
  return { save, saving: create.isPending || post.isPending };
}
