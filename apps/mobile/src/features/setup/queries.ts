import { type BooksRequest, type BranchRequest, type BusinessRequest, type CompanyRequest, isApiError, type ItemCreateRequest, type LicencesRequest } from "@marunthagam/api-client";
import type { LicenceKind } from "@marunthagam/validation";
import { isFullPin } from "@marunthagam/validation";
import { type QueryKey, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/api/client";
import { type PhoneFile, uploadForm } from "@/devices/upload";

const DAY = 24 * 60 * 60_000;
const key = (...rest: string[]) => ["onboarding", ...rest];
const READINESS = key("go-live");

export const useChecklist = (enabled = true) => useQuery({ queryKey: key(), enabled, queryFn: () => api.get("/api/v1/onboarding"), staleTime: 60_000 });
/** Lists, states and setting definitions: they hardly ever change. */
export const useOptions = () => useQuery({ queryKey: key("options"), queryFn: () => api.get("/api/v1/onboarding/options"), staleTime: 30 * 60_000 });
export const useBusiness = () => useQuery({ queryKey: key("business"), queryFn: () => api.get("/api/v1/onboarding/business") });
export const useCompany = () => useQuery({ queryKey: key("company"), queryFn: async () => (await api.get("/api/v1/onboarding/company")) ?? null });
export const useLicences = () => useQuery({ queryKey: key("licences"), queryFn: () => api.get("/api/v1/onboarding/licences") });
export const useBranches = () => useQuery({ queryKey: key("branches"), queryFn: () => api.get("/api/v1/onboarding/branches") });
export const useBooks = () => useQuery({ queryKey: key("books"), queryFn: async () => (await api.get("/api/v1/onboarding/books")) ?? null });
export const useConfiguration = () => useQuery({ queryKey: key("configuration"), queryFn: () => api.get("/api/v1/onboarding/configuration") });
export const useReadiness = () => useQuery({ queryKey: READINESS, queryFn: () => api.get("/api/v1/onboarding/go-live"), staleTime: 0 });

/** Every saved step changes what is done and what is missing. `also`: answers elsewhere in the app that it changes too. */
function useSave<Body, Answer>(save: (body: Body) => Promise<Answer>, saved?: QueryKey, also: QueryKey[] = []) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: save,
    onSuccess: async (answer) => {
      if (saved) qc.setQueryData(saved, answer);
      await Promise.all([qc.invalidateQueries({ queryKey: key(), exact: true }), ...[READINESS, ...also].map((queryKey) => qc.invalidateQueries({ queryKey }))]);
    },
  });
}

/** The type of business decides the edition, and so the menu. */
export const useSaveBusiness = () => useSave((body: BusinessRequest) => api.put("/api/v1/onboarding/business", { body }), key("business"), [["edition"], key("licences")]);
export const useSaveCompany = () => useSave((body: CompanyRequest) => api.put("/api/v1/onboarding/company", { body }), key("company"), [key("branches")]);
export const useSaveBooks = () => useSave((body: BooksRequest) => api.put("/api/v1/onboarding/books", { body }), key("books"), [["first-bill"]]);
export const useSaveConfiguration = () => useSave((settings: Record<string, string>) => api.put("/api/v1/onboarding/configuration", { body: { settings } }), key("configuration"));
export const useSaveBranch = () =>
  useSave(({ id, body }: { id?: string; body: BranchRequest }) => (id ? api.put("/api/v1/onboarding/branches/{id}", { params: { id }, body }) : api.post("/api/v1/onboarding/branches", { body })), undefined, [key("branches"), ["branches"]]);
export const useChooseData = () => useSave((path: string) => api.post("/api/v1/onboarding/data", { body: { path } }), key());
export const useGoLive = () => useSave((goLiveDate: string) => api.post("/api/v1/onboarding/go-live", { body: { goLiveDate } }), READINESS);

/** The licences first: a photo belongs to a saved one. Saving again changes nothing, so a failed photo is simply sent again. */
export const useSaveLicences = () =>
  useSave(async ({ body, photos }: { body: LicencesRequest; photos: Partial<Record<LicenceKind, PhoneFile>> }) => {
    await api.put("/api/v1/onboarding/licences", { body });
    for (const [kind, photo] of Object.entries(photos)) {
      await api.put("/api/v1/onboarding/licences/{kind}/scan", { params: { kind: kind as LicenceKind }, formData: uploadForm(photo) });
      photo.discard();
    }
    return api.get("/api/v1/onboarding/licences");
  }, key("licences"));

// ---------------------------------------------------------------- confirming the account

const VERIFICATION = ["verification"];
/** Asked again while the email waits: the person opens the link in another app and comes back. */
export const useVerification = () => useQuery({ queryKey: VERIFICATION, queryFn: () => api.get("/api/v1/auth/verification"), refetchInterval: (q) => (q.state.data && !q.state.data.emailVerified ? 10_000 : false) });
export const useSendCode = () => useMutation({ mutationFn: () => api.post("/api/v1/auth/verify-mobile/send") });
export const useResendEmail = () => useMutation({ mutationFn: () => api.post("/api/v1/auth/verify-email/resend") });
export function useVerifyMobile() {
  const qc = useQueryClient();
  return useMutation({ mutationFn: (code: string) => api.post("/api/v1/auth/verify-mobile", { body: { code } }), onSuccess: () => qc.invalidateQueries({ queryKey: VERIFICATION }) });
}

// ---------------------------------------------------------------- look-ups that fill a form

export const useGstin = () => useMutation({ mutationFn: (gstin: string) => api.get("/api/v1/gstin-verifications/{gstin}", { params: { gstin } }) });

/** `null`: nobody knows this PIN. */
export const usePincode = (pin: string) =>
  useQuery({
    queryKey: ["pincode", pin],
    enabled: isFullPin(pin),
    staleTime: DAY,
    queryFn: async () => {
      try {
        return await api.get("/api/v1/reference/pincodes/{pincode}", { params: { pincode: pin } });
      } catch (e) {
        if (isApiError(e) && e.status === 404) return null;
        throw e;
      }
    },
  });

/** How the first bill's number will look. Made by the server with the branch and the books. */
export const useFirstBill = (enabled: boolean) =>
  useQuery({ queryKey: ["first-bill"], enabled, queryFn: async () => (await api.get("/api/v1/number-series", { query: { docType: "INV", size: 1 } })).items?.[0]?.preview ?? null });

// ---------------------------------------------------------------- medicines

const MEDICINES = ["items", "count"];
export const useMedicineCount = (enabled: boolean) => useQuery({ queryKey: MEDICINES, enabled, queryFn: async () => (await api.get("/api/v1/items", { query: { size: 1 } })).totalItems ?? 0 });
export const useAddOptions = () => useQuery({ queryKey: ["items", "add-options"], queryFn: () => api.get("/api/v1/items/add-options"), staleTime: 5 * 60_000 });
export const useHsnTax = (hsn: string, enabled: boolean) => useQuery({ queryKey: ["hsn-tax", hsn], enabled, staleTime: DAY, queryFn: () => api.get("/api/v1/items/hsn-tax", { query: { hsn } }) });
export function useAddMedicine() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ body, id }: { body: ItemCreateRequest; id: string }) => api.post("/api/v1/items", { body, idempotencyKey: id }),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["items"] }),
  });
}

// ---------------------------------------------------------------- a file with medicines or stock

const POLL_MS = 1500;
const job = (id: string) => ["import", id];
export const useImportTypes = () => useQuery({ queryKey: ["import-types"], queryFn: () => api.get("/api/v1/imports/types"), staleTime: 5 * 60_000 });
export const useUpload = () =>
  useMutation({ mutationFn: ({ type, file, createMissing, id }: { type: string; file: PhoneFile; createMissing: boolean; id: string }) => api.post("/api/v1/imports", { formData: uploadForm(file, { type, ...(createMissing ? { createMissing: "true" } : {}) }), idempotencyKey: id }) });
export const isWorking = (status: string | undefined) => status === "UPLOADED" || status === "VALIDATING" || status === "COMMITTING";
/** Followed until the server is done with it. */
export const useImport = (id: string) => useQuery({ queryKey: job(id), queryFn: () => api.get("/api/v1/imports/{id}", { params: { id } }), refetchInterval: (q) => (isWorking(q.state.data?.status) ? POLL_MS : false) });
export const useWrongRows = (id: string, enabled: boolean) => useQuery({ queryKey: [...job(id), "errors"], enabled, queryFn: () => api.get("/api/v1/imports/{id}/rows", { params: { id }, query: { status: "ERROR", page: 0, size: 20 } }) });
export function useImportWrite(id: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ what, version }: { what: "approve" | "discard"; version: number }) => api.post(what === "approve" ? "/api/v1/imports/{id}/approve" : "/api/v1/imports/{id}/discard", { params: { id }, ifMatch: version }),
    onSuccess: (answer) => qc.setQueryData(job(id), answer),
  });
}
