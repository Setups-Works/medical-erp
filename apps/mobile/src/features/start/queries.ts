import { useQuery } from "@tanstack/react-query";
import { api } from "@/api/client";
import { env } from "@/config/env";

/** Asks the server for its public sign-up options: the smallest call that proves the address, the network and the API work. */
export const useServerCheck = () =>
  useQuery({
    queryKey: ["server-check"],
    queryFn: ({ signal }) => api.get("/api/v1/auth/signup/options", { signal }),
    enabled: env.apiUrl !== "",
  });
