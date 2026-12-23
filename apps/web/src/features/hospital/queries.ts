"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- hospital pharmacy and received prescriptions (INT-07, INT-08, INT-09, INT-13, INT-14)

export const useAdmissions = (status: string, ipNo: string, page: number, enabled: boolean) =>
  useQuery({ queryKey: keys.hospital.admissions(status, ipNo, page), queryFn: () => api.get("/api/v1/hospital/admissions", { query: { status: status || undefined, ipNo: ipNo || undefined, page } }), enabled });
export const useAdmission = (id: string) => useQuery({ queryKey: keys.hospital.admission(id), queryFn: () => api.get("/api/v1/hospital/admissions/{id}", { params: { id } }), enabled: id !== "" });
export const usePayers = (enabled: boolean) => useQuery({ queryKey: keys.hospital.payers, queryFn: () => api.get("/api/v1/hospital/payers"), enabled });
export const useClaims = (enabled: boolean) => useQuery({ queryKey: keys.hospital.claims, queryFn: () => api.get("/api/v1/hospital/claims"), enabled });
export const usePrescriptions = (status: string, page: number, enabled: boolean) =>
  useQuery({ queryKey: keys.hospital.prescriptions(status, page), queryFn: () => api.get("/api/v1/eprescriptions", { query: { status, page } }), enabled });
/** The branches the person can bill at, from the counter's options. */
export const useBillingBranches = () => useQuery({ queryKey: keys.pos.options, queryFn: () => api.get("/api/v1/pos/options") });

function useWrite<T, R>(fn: (v: T) => Promise<R>) {
  const qc = useQueryClient();
  return useMutation({ mutationFn: fn, onSettled: () => { void qc.invalidateQueries({ queryKey: keys.hospital.all }); } });
}

type Admit = { branchId: string; ipNo: string; patient: { name: string; age?: number; mobile?: string }; ward: string; bed?: string; doctorName?: string; payerId?: string; payerRef?: string };
type PayerBody = { name: string; type: string; copayPct: number; active: boolean };

export const useAdmit = () => useWrite((body: Admit) => api.post("/api/v1/hospital/admissions", { body }));
export const useSavePayer = () => useWrite(({ id, version, body }: { id?: string; version?: number; body: PayerBody }) =>
  id ? api.put("/api/v1/hospital/payers/{id}", { params: { id }, body, ifMatch: version }) : api.post("/api/v1/hospital/payers", { body }));
export const useRaiseIndent = (id: string) => useWrite((body: { refNo: string; lines: { itemName: string; itemId?: string; qty: number }[] }) => api.post("/api/v1/hospital/admissions/{id}/indents", { params: { id }, body }));
export const useCloseIndent = () => useWrite(({ id, status }: { id: string; status: "ISSUED" | "CANCELLED" }) => api.post("/api/v1/hospital/indents/{id}/close", { params: { id }, body: { status } }));
export const useAddBill = (id: string) => useWrite((body: { billNo: string; indentId?: string }) => api.post("/api/v1/hospital/admissions/{id}/bills", { params: { id }, body }));
export const useDischarge = (id: string) => useWrite(() => api.post("/api/v1/hospital/admissions/{id}/discharge", { params: { id }, body: {} }));
export const useCancelAdmission = (id: string) => useWrite(() => api.post("/api/v1/hospital/admissions/{id}/cancel", { params: { id } }));
export const useStartClaim = () => useWrite((id: string) => api.post("/api/v1/hospital/admissions/{id}/claim", { params: { id } }));
export const useChangeClaim = () => useWrite(({ id, version, body }: { id: string; version: number; body: { status: string; claimRef?: string; approved?: number; settled?: number } }) =>
  api.put("/api/v1/hospital/claims/{id}", { params: { id }, body, ifMatch: version }));
export const useDispense = () => useWrite(({ id, branchId, billNo }: { id: string; branchId: string; billNo: string }) => api.post("/api/v1/eprescriptions/{id}/dispensed", { params: { id }, body: { branchId, billNo } }));
export const useRejectPrescription = () => useWrite(({ id, reason }: { id: string; reason: string }) => api.post("/api/v1/eprescriptions/{id}/reject", { params: { id }, body: { reason } }));
export const useItemSearch = (q: string) => useQuery({ queryKey: ["hospital-items", q], queryFn: () => api.get("/api/v1/items/search", { query: { q } }), enabled: q.trim().length >= 3, retry: false });
