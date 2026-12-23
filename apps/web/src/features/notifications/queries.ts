"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

export const NOTIFICATION_PAGE_SIZE = 25;

const k = keys.notifications;

/** My notifications, newest first (NTF-01). Needs only a signed-in person. */
export const useNotifications = (unread: boolean, page: number, pollMs?: number, background = false) =>
  useQuery({
    queryKey: k.list(unread, page),
    queryFn: () => api.get("/api/v1/notifications", { query: { unread, page, size: NOTIFICATION_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    refetchInterval: pollMs ?? false,
    refetchIntervalInBackground: background,
  });

/** How many I haven't read, for the bell in the top bar. Checked every minute. */
export const useUnreadCount = () => useQuery({ queryKey: k.unread, queryFn: () => api.get("/api/v1/notifications/unread-count"), refetchInterval: 60_000 });

/** Marking read changes the list, the unread filter and the count, so everything under "notifications" is refreshed (not the rules). */
function useRefreshInbox() {
  const qc = useQueryClient();
  return () => qc.invalidateQueries({ queryKey: k.all, predicate: (q) => q.queryKey[1] !== "rules" });
}

export function useMarkRead() {
  const refresh = useRefreshInbox();
  return useMutation({ mutationFn: (id: string) => api.post("/api/v1/notifications/{id}/read", { params: { id } }), onSuccess: refresh });
}

export function useMarkAllRead() {
  const refresh = useRefreshInbox();
  return useMutation({ mutationFn: () => api.post("/api/v1/notifications/read-all", {}), onSuccess: refresh });
}

/** The five alert rules with this business's choice (NTF-05). Needs notification.rule.view; the API checks it. */
export const useAlertRules = (enabled: boolean) =>
  useQuery({ queryKey: k.rules, queryFn: () => api.get("/api/v1/alert-rules"), enabled });

/** Sends the version the rule was read at as If-Match (0 when never saved). */
export function useSaveAlertRule() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ code, enabled, threshold, version }: { code: string; enabled: boolean; threshold: number | null; version: number }) =>
      api.put("/api/v1/alert-rules/{code}", { params: { code }, body: { enabled, threshold: threshold ?? undefined }, ifMatch: version }),
    // Also after a failed save: a 409 means the rule changed under us, so the row should see the new version.
    onSettled: () => qc.invalidateQueries({ queryKey: k.rules }),
  });
}

/** Which alerts I get (ADM-04). My own inbox, so no permission. */
export const useMyAlerts = () => useQuery({ queryKey: k.myChoices, queryFn: () => api.get("/api/v1/notification-choices/mine") });

/** Which roles get which alert. Needs notification.rule.view; the API checks it. */
export const useRoleAlerts = (enabled: boolean) => useQuery({ queryKey: k.roleChoices, queryFn: () => api.get("/api/v1/notification-choices/roles"), enabled });

export function useSetMyAlert() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ code, enabled }: { code: string; enabled: boolean }) => api.put("/api/v1/notification-choices/mine/{code}", { params: { code }, body: { enabled } }),
    onSettled: () => qc.invalidateQueries({ queryKey: k.myChoices }),
  });
}

export function useSetRoleAlert() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ role, code, enabled }: { role: string; code: string; enabled: boolean }) => api.put("/api/v1/notification-choices/roles/{role}/{code}", { params: { role, code }, body: { enabled } }),
    // A role switch can change what I get myself.
    onSettled: () => Promise.all([qc.invalidateQueries({ queryKey: k.roleChoices }), qc.invalidateQueries({ queryKey: k.myChoices })]),
  });
}

/** Email, SMS and WhatsApp with whether each can send now (ADM-04). Any signed-in person. */
export const useChannels = () => useQuery({ queryKey: k.channels, queryFn: () => api.get("/api/v1/notification-channels") });

/** The extra channels I get each alert on. */
export const useMyChannels = () => useQuery({ queryKey: k.myChannels, queryFn: () => api.get("/api/v1/notification-channels/mine") });

/** The extra channels per role. Needs notification.rule.view; the API checks it. */
export const useRoleChannels = (enabled: boolean) => useQuery({ queryKey: k.roleChannels, queryFn: () => api.get("/api/v1/notification-channels/roles"), enabled });

export function useSetMyChannel() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ code, channel, enabled }: { code: string; channel: string; enabled: boolean }) =>
      api.put("/api/v1/notification-channels/mine/{code}/{channel}", { params: { code, channel }, body: { enabled } }),
    onSettled: () => qc.invalidateQueries({ queryKey: k.channels }),
  });
}

export function useSetRoleChannel() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ role, code, channel, enabled }: { role: string; code: string; channel: string; enabled: boolean }) =>
      api.put("/api/v1/notification-channels/roles/{role}/{code}/{channel}", { params: { role, code, channel }, body: { enabled } }),
    onSettled: () => qc.invalidateQueries({ queryKey: k.channels }),
  });
}
