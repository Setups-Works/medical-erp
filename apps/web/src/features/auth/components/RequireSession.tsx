"use client";

import { usePathname, useRouter } from "next/navigation";
import { useEffect } from "react";
import { Skeleton } from "@marunthagam/ui";
import { api } from "@/lib/api";
import { isOfflineWorkOpen, opensOffline } from "@/lib/offlinePage";
import { useSession } from "../queries";

const TRY_AGAIN_MS = 10_000;

/**
 * Signed-in pages: waits for the session restore, sends anonymous visitors to /login with ?next=. When the API can't be reached
 * nobody knows whether there is a session, so a page that works offline is shown as `offline`, outside the app's frame, and the
 * session is asked for again until there is an answer.
 */
export function RequireSession({ children, offline }: { children: React.ReactNode; offline?: React.ReactNode }) {
  // dataUpdatedAt is read so that a second "nobody" also renders: the reason may have changed from "no connection" to "signed out".
  const { data, isSuccess, isError, dataUpdatedAt, refetch } = useSession();
  const router = useRouter();
  const pathname = usePathname();
  const anonymous = isError || (isSuccess && !data);
  const cutOff = anonymous && Boolean(offline) && opensOffline(pathname) && api.isUnreachable();

  useEffect(() => {
    if (!cutOff) return;
    // The page moves into the app's frame when the session is back, which would close an order being typed.
    const again = () => {
      if (!isOfflineWorkOpen()) void refetch();
    };
    const timer = setInterval(again, TRY_AGAIN_MS);
    window.addEventListener("online", again);
    return () => {
      clearInterval(timer);
      window.removeEventListener("online", again);
    };
  }, [cutOff, refetch]);

  useEffect(() => {
    if (anonymous && !cutOff) router.replace(`/login/?next=${encodeURIComponent(pathname)}`);
  }, [anonymous, cutOff, dataUpdatedAt, pathname, router]);

  if (data) return <>{children}</>;
  if (cutOff) return <>{offline}</>;
  return (
    <div className="mx-auto flex max-w-[640px] flex-col gap-3 p-6" aria-busy="true" aria-label="Loading">
      <Skeleton className="h-8 w-1/2" />
      <Skeleton className="h-4 w-3/4" />
      <Skeleton className="h-40 w-full" />
    </div>
  );
}
