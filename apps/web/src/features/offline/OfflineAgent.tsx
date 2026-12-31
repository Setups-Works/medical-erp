"use client";

import { useEffect } from "react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useThisDevice } from "@/features/devices/sessionQueries";
import { useMyEdition } from "@/features/edition/queries";
import { usePermissions } from "@/hooks/usePermissions";
import { api } from "@/lib/api";
import { deviceBridge } from "@/lib/desktopDevice";
import { keys } from "@/lib/query/keys";
import { forgetOfflineSession, rememberOfflineSession } from "@/lib/offlineSession";
import { sessionStore, useSessionUser } from "@/lib/session";
import { connectionStore, useReachable } from "@/stores/connection";
import { useCounterLocked } from "@/stores/counterLock";
import { usePractising } from "@/stores/practice";
import { useOfflineState } from "./store";
import { loadOffline, syncNow } from "./sync";

const PASS_MS = 30_000;
const PING_MS = 10_000;

/**
 * Desktop only (DSK-02): keeps the offline copy fresh, sends waiting bills as soon as the server answers again, and
 * remembers who is signed in for a restart without a connection. In a browser it does nothing.
 */
export function OfflineAgent() {
  const bridge = deviceBridge();
  const user = useSessionUser();
  const reachable = useReachable();
  const practising = usePractising();
  const locked = useCounterLocked();
  const permissions = usePermissions();
  const device = useThisDevice();
  const qc = useQueryClient();
  const me = useQuery({ queryKey: [...keys.me, user?.id ?? ""], queryFn: () => api.get("/api/v1/auth/me"), enabled: false });
  const edition = useMyEdition().data;
  const active = Boolean(bridge?.catalogue && user && device.data && !practising && permissions.has("sales.bill.create"));

  useEffect(() => {
    void loadOffline();
  }, [user?.id]);

  useEffect(() => {
    // A locked counter (PLT-10) must not open by restarting it without a connection.
    if (locked) void forgetOfflineSession();
    else if (bridge?.session && user && me.data && reachable && !practising && sessionStore.accessToken()) void rememberOfflineSession({ user, me: me.data, edition, savedAt: Date.now() });
  }, [bridge, user, me.data, me.dataUpdatedAt, edition, reachable, practising, locked]);

  useEffect(() => {
    if (!active || !reachable) return;
    const pass = () =>
      void syncNow().then(() => {
        // The sign-in cookie was refused after an offline restart: nobody is signed in any more.
        if (!sessionStore.get()) qc.setQueryData(keys.session, null);
      });
    pass();
    const timer = setInterval(pass, PASS_MS);
    return () => clearInterval(timer);
  }, [active, reachable, qc]);

  // Bills held here went to the branch's held bills, or came off them.
  const heldHere = useOfflineState().held.length;
  useEffect(() => {
    void qc.invalidateQueries({ queryKey: keys.heldBills.all });
  }, [heldHere, qc]);

  // While cut off, ask now and then: any answer at all marks the server as back (lib/api.ts).
  useEffect(() => {
    if (!bridge?.catalogue || reachable) return;
    const ping = () => void api.get("/api/v1/auth/me").catch(() => undefined);
    const timer = setInterval(ping, PING_MS);
    window.addEventListener("online", ping);
    return () => {
      clearInterval(timer);
      window.removeEventListener("online", ping);
    };
  }, [bridge, reachable]);

  // A browser has no bridge: the network coming back is enough to believe the server again.
  useEffect(() => {
    if (bridge?.catalogue) return;
    const back = () => connectionStore.set(true);
    window.addEventListener("online", back);
    return () => window.removeEventListener("online", back);
  }, [bridge]);

  return null;
}
