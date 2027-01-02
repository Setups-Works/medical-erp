import { useMutation, useQuery } from "@tanstack/react-query";
import { api } from "@/api/client";
import { queryClient } from "@/api/queryClient";

const KEY = ["sign-in-sessions"];
const end = (id: string) => api.delete("/api/v1/auth/sessions/{id}", { params: { id } });
const askAgain = () => queryClient.invalidateQueries({ queryKey: KEY });

/** Where this person is signed in, the last used first. Not kept on the phone: an old list would be wrong. */
export const useSessions = () => useQuery({ queryKey: KEY, queryFn: ({ signal }) => api.get("/api/v1/auth/sessions", { signal }), staleTime: 0 });

export const useEndSession = () => useMutation({ mutationFn: end, onSettled: askAgain });

/** Stops at the first failure; the list then shows what is left. */
export const useEndOtherSessions = () =>
  useMutation({
    mutationFn: async (ids: string[]) => {
      for (const id of ids) await end(id);
    },
    onSettled: askAgain,
  });
