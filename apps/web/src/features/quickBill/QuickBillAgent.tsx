"use client";

import { useEffect } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { keys } from "@/lib/query/keys";
import { useSessionUser } from "@/lib/session";
import { useQueuedBills } from "./queue";
import { sendQueuedBills } from "./send";

const RETRY_MS = 15_000;

/** Sends bills waiting on this phone (MOB-06) from any page: now, when the network returns, and every few seconds. */
export function QuickBillAgent() {
  const user = useSessionUser();
  const waiting = useQueuedBills(user).filter((b) => !b.problem).length;
  const qc = useQueryClient();
  useEffect(() => {
    if (waiting === 0) return;
    const pass = () =>
      void sendQueuedBills().then((sent) => {
        if (sent === 0) return;
        toast.success(`${sent} waiting bill${sent === 1 ? "" : "s"} saved.`);
        void qc.invalidateQueries({ queryKey: keys.pos.all });
        void qc.invalidateQueries({ queryKey: keys.sales.all });
      });
    pass();
    const timer = setInterval(pass, RETRY_MS);
    window.addEventListener("online", pass);
    return () => {
      clearInterval(timer);
      window.removeEventListener("online", pass);
    };
  }, [waiting, qc]);
  return null;
}
