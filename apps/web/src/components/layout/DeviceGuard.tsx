"use client";

import { useRouter } from "next/navigation";
import { useCallback, useEffect } from "react";
import { toast } from "sonner";
import { sendWaitingBills } from "@/features/pos/offlineQueue";
import { useLogout } from "@/features/auth/queries";
import { useThisDevice, useThisDeviceStatus } from "@/features/devices/sessionQueries";
import { deviceBridge } from "@/lib/desktopDevice";
import { usePractising } from "@/stores/practice";

/**
 * Desktop only (SEC-09, DSK-05): signs out when the computer sits idle or is locked, and erases local data when the
 * server says this computer has been retired. In a browser it does nothing.
 */
export function DeviceGuard() {
  const router = useRouter();
  const { mutate: logout } = useLogout();
  const device = useThisDevice();
  // The practice company (AUT-12) doesn't know this computer: its answer must never look like "retired" and erase data.
  const practising = usePractising();
  const status = useThisDeviceStatus(practising ? undefined : device.data?.id);
  const signOut = useCallback(() => logout(undefined, { onSettled: () => router.replace("/login/") }), [logout, router]);

  useEffect(() => deviceBridge()?.onIdleLock(signOut), [signOut]);

  // Bills saved while the server was unreachable (SEC-02) are sent as soon as it answers again.
  const linked = Boolean(device.data) && !practising;
  useEffect(() => {
    if (!linked) return;
    let busy = false;
    const send = async () => {
      if (busy) return;
      busy = true;
      try {
        const { sent, heldBack } = await sendWaitingBills();
        if (sent > 0) toast.success(`${sent} saved bill${sent === 1 ? "" : "s"} sent.`);
        if (heldBack > 0) toast.error(`${heldBack} saved bill${heldBack === 1 ? " was" : "s were"} held back. See Devices.`);
      } finally {
        busy = false;
      }
    };
    void send();
    const timer = setInterval(() => void send(), 30_000);
    window.addEventListener("online", send);
    return () => {
      clearInterval(timer);
      window.removeEventListener("online", send);
    };
  }, [linked]);

  const retired = !practising && status.data?.active === false;
  useEffect(() => {
    if (!retired) return;
    void deviceBridge()?.device.wipe().then(signOut);
  }, [retired, signOut]);
  return null;
}
