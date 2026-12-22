"use client";

import { useRouter } from "next/navigation";
import { useCallback, useEffect } from "react";
import { useLogout } from "@/features/auth/queries";
import { useThisDevice, useThisDeviceStatus } from "@/features/devices/sessionQueries";
import { deviceBridge } from "@/lib/desktopDevice";

/**
 * Desktop only (SEC-09, DSK-05): signs out when the computer sits idle or is locked, and erases local data when the
 * server says this computer has been retired. In a browser it does nothing.
 */
export function DeviceGuard() {
  const router = useRouter();
  const { mutate: logout } = useLogout();
  const device = useThisDevice();
  const status = useThisDeviceStatus(device.data?.id);
  const signOut = useCallback(() => logout(undefined, { onSettled: () => router.replace("/login/") }), [logout, router]);

  useEffect(() => deviceBridge()?.onIdleLock(signOut), [signOut]);

  const retired = status.data?.active === false;
  useEffect(() => {
    if (!retired) return;
    void deviceBridge()?.device.wipe().then(signOut);
  }, [retired, signOut]);
  return null;
}
