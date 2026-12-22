"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- Custom fields (PLT-30)

export const useCustomFieldOptions = () => useQuery({ queryKey: keys.customFields.options, queryFn: () => api.get("/api/v1/custom-fields/options") });
export const useCustomFields = (target: string | undefined, enabled = true) => useQuery({ queryKey: keys.customFields.list(target), queryFn: () => api.get("/api/v1/custom-fields", { query: { target } }), enabled });
export const useCustomFieldValues = (target: string, recordId: string, enabled = true) =>
  useQuery({ queryKey: keys.customFields.values(target, recordId), queryFn: () => api.get("/api/v1/custom-fields/values", { query: { target, recordId } }), enabled: enabled && recordId !== "" });

function useWrite<T, R>(fn: (v: T) => Promise<R>) {
  const qc = useQueryClient();
  return useMutation({ mutationFn: fn, onSettled: () => { void qc.invalidateQueries({ queryKey: keys.customFields.all }); } });
}

export type NewFieldBody = { id: string; target: string; key: string; label: string; type: string; options?: string[]; required: boolean; searchable: boolean; printable: boolean };
export type FieldChange = { label: string; options?: string[]; required: boolean; searchable: boolean; printable: boolean; active: boolean };
/** The id is made once per form, so a double click or a retry makes one field. */
export const useCreateCustomField = () => useWrite((body: NewFieldBody) => api.post("/api/v1/custom-fields", { body }));
export const useChangeCustomField = () => useWrite(({ id, version, body }: { id: string; version: number; body: FieldChange }) => api.put("/api/v1/custom-fields/{id}", { params: { id }, body, ifMatch: version }));
export const useSaveCustomFieldValues = () => useWrite((body: { target: string; recordId: string; values: Record<string, string> }) => api.put("/api/v1/custom-fields/values", { body }));
