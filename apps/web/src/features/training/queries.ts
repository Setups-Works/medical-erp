"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

export const TRAINING_PAGE_SIZE = 50;

export const useMyTraining = () => useQuery({ queryKey: keys.training.mine, queryFn: () => api.get("/api/v1/training") });

export const useTrainingStaff = (q: string, page: number) =>
  useQuery({
    queryKey: keys.training.staff(q, page),
    queryFn: () => api.get("/api/v1/training/staff", { query: { q: q || undefined, page, size: TRAINING_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
  });

function useChange<V, R>(run: (v: V) => Promise<R>) {
  const qc = useQueryClient();
  return useMutation({ mutationFn: run, onSettled: () => qc.invalidateQueries({ queryKey: keys.training.all }) });
}

export const useAnswerQuiz = (code: string) =>
  useChange((v: { version: number; answers: number[] }) => api.post("/api/v1/training/lessons/{code}/attempts", { params: { code }, body: v }));

export const useGetCertificate = () => useChange(() => api.post("/api/v1/training/certificate"));
