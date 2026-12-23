"use client";

import { useRouter } from "next/navigation";
import { useCallback, useEffect } from "react";
import { toast } from "sonner";
import { sendWaitingBills } from "@/features/pos/offlineQueue";
import { useLogout } from "@/features/auth/queries";
import { canUnlockWithPin, useMyCounterPin } from "@/features/counterPin/queries";
import { useThisDevice, useThisDeviceStatus } from "@/features/devices/sessionQueries";
import { deviceBridge } from "@/lib/desktopDevice";
import { isPractising, usePractising } from "@/stores/practice";
import { counterLock, useCounterLocked } from "@/stores/counterLock";

/**
 * Desktop only (SEC-09, DSK-05): when the computer sits idle or is locked, shows the lock screen for a person with a
 * counter PIN (PLT-10, the bill stays) and signs anyone else out; erases local data when the server says this computer
 * has been retired. In a browser it does nothing.
 */
export function DeviceGuard() {
  const router = useRouter();
  const { mutate: logout } = useLogout();
  const device = useThisDevice();
  // The practice company (AUT-12) doesn't know this computer: its answer must never look like "retired" and erase data.
  const practising = usePractising();
  const status = useThisDeviceStatus(practising ? undefined : device.data?.id);
  const signOut = useCallback(() => logout(undefined, { onSettled: () => router.replace("/login/") }), [logout, router]);

  const idle = useCallback(async () => {
    if (counterLock.isLocked()) return;
    // Without an answer from the server a locked screen could not be opened, so signing out stays the fallback.
    if (!isPractising() && (await canUnlockWithPin())) counterLock.lock();
    else signOut();
  }, [signOut]);
  useEffect(() => deviceBridge()?.onIdleLock(() => void idle()), [idle]);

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

  // "Counter PIN set on first login" (ONBOARDING.md step 9): asked once, on a registered counter computer.
  const pin = useMyCounterPin(linked);
  const needsPin = pin.data?.set === false && pin.data.allowed === true;
  const locked = useCounterLocked();
  useEffect(() => {
    // It would cover the lock screen's buttons on a small screen.
    if (locked) toast.dismiss("counter-pin");
    if (!needsPin || locked) return;
    toast.info("Set a counter PIN to switch users quickly on this computer.", {
      id: "counter-pin",
      duration: 10_000,
      action: { label: "Set PIN", onClick: () => router.push("/me/counter-pin/") },
    });
  }, [needsPin, locked, router]);

  const retired = !practising && status.data?.active === false;
  useEffect(() => {
    if (!retired) return;
    void deviceBridge()?.device.wipe().then(signOut);
  }, [retired, signOut]);
  return null;
}
