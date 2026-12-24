"use client";

import { useRouter } from "next/navigation";
import { useState } from "react";
import { Button, Callout, Dialog, DialogContent, Field, Input, PasswordInput, Skeleton } from "@marunthagam/ui";
import { isApiError } from "@marunthagam/api-client";
import { useLogout } from "@/features/auth/queries";
import { useThisDevice } from "@/features/devices/sessionQueries";
import { problemMessage } from "@/lib/problem";
import { useSessionUser } from "@/lib/session";
import { useCounterLocked } from "@/stores/counterLock";
import { useCounterPeople, useSwitchUser, useUnlockWithPassword } from "../queries";

/**
 * The counter lock screen (PLT-10, Ctrl+Alt+L and the desktop idle lock). It covers the page without leaving it, so the
 * bill being made and the held bills stay. On a registered counter computer anyone with a counter PIN can take over;
 * the signed-in person can always use their password.
 */
export function LockScreen() {
  const locked = useCounterLocked();
  return locked ? <Locked /> : null;
}

function failureText(error: unknown, fallback: string) {
  if (isApiError(error) && error.status === 0) return "No connection. Try again, or sign out.";
  if (isApiError(error) && error.status === 401 && error.code !== "AUTH_INVALID_CREDENTIALS") {
    return error.code === "AUTH_STEP_UP_REQUIRED" ? "This sign-in needs your passkey. Sign out and sign in again." : "The session has ended. Sign out and sign in again.";
  }
  return problemMessage(error, fallback);
}

function Locked() {
  const user = useSessionUser();
  const router = useRouter();
  const logout = useLogout();
  const device = useThisDevice();
  const people = useCounterPeople(Boolean(device.data));
  const switchUser = useSwitchUser();
  const unlock = useUnlockWithPassword();
  const [picked, setPicked] = useState<string>();
  const [wantsPassword, setWantsPassword] = useState(false);
  const [secret, setSecret] = useState("");
  const [error, setError] = useState<string | null>(null);

  const list = [...(people.data?.items ?? [])].sort((a, b) => Number(b.userId === user?.id) - Number(a.userId === user?.id));
  const chosen = list.find((p) => p.userId === picked) ?? list[0];
  const usePassword = wantsPassword || !chosen;
  const busy = switchUser.isPending || unlock.isPending;
  // The field waits for the list: swapping password for PIN under someone's fingers would mix up what they typed.
  const loading = device.isLoading || people.isLoading;

  const clear = () => {
    setSecret("");
    setError(null);
  };

  const submit = async (event: React.FormEvent) => {
    event.preventDefault();
    if (busy) return;
    if (!secret) {
      setError(usePassword ? "Enter your password." : "Enter the PIN.");
      return;
    }
    setError(null);
    try {
      if (usePassword) await unlock.mutateAsync({ identifier: user?.email ?? "", password: secret });
      else await switchUser.mutateAsync({ userId: chosen.userId ?? "", pin: secret });
    } catch (e) {
      setSecret("");
      setError(failureText(e, "Couldn’t unlock. Try again."));
    }
  };

  return (
    <Dialog open>
      <DialogContent
        title="Screen locked"
        description={usePassword ? `Enter the password of ${user?.fullName ?? "the signed-in person"}.` : "Choose your name and enter your counter PIN."}
        hideClose
        onEscapeKeyDown={(e) => e.preventDefault()}
        onInteractOutside={(e) => e.preventDefault()}
        // Keys typed here never reach the page underneath (F10 must not post a bill from a locked screen).
        onKeyDown={(e) => e.stopPropagation()}
        // Opaque and above every other layer: customer and bill details stay out of sight.
        className="z-[70] shadow-none ring-[100vmax] ring-paper"
        data-testid="lock-screen-dialog"
      >
        {loading && <Skeleton className="h-32" />}
        {!loading && !usePassword && (
          <div className="flex flex-col gap-1" role="group" aria-label="Who are you?">
            {list.map((p) => (
              <Button
                key={p.userId}
                type="button"
                variant={p.userId === chosen.userId ? "outline" : "ghost"}
                className="justify-start"
                aria-pressed={p.userId === chosen.userId}
                onClick={() => {
                  setPicked(p.userId);
                  clear();
                  document.getElementById("counter-secret")?.focus();
                }}
                data-testid="lock-person"
              >
                <span className="min-w-0 truncate">{p.userId === user?.id ? `${p.fullName} (you)` : p.fullName}</span>
              </Button>
            ))}
          </div>
        )}
        {!loading && (
        <form onSubmit={submit} noValidate className="flex flex-col gap-3">
          {error && (
            <div data-testid="lock-error">
              <Callout tone="critical">{error}</Callout>
            </div>
          )}
          <Field label={usePassword ? "Password" : "Counter PIN"}>
            {usePassword ? (
              <PasswordInput key="password" id="counter-secret" autoFocus autoComplete="current-password" value={secret} onChange={(e) => setSecret(e.target.value)} data-testid="lock-password" />
            ) : (
              <Input key="pin" id="counter-secret" type="password" inputMode="numeric" autoFocus autoComplete="off" value={secret} onChange={(e) => setSecret(e.target.value.replace(/\D/g, ""))} data-testid="lock-pin" />
            )}
          </Field>
          <Button type="submit" loading={busy} data-testid="lock-unlock">
            Unlock
          </Button>
        </form>
        )}
        <div className="flex flex-wrap justify-between gap-2">
          {chosen ? (
            <Button
              variant="ghost"
              size="sm"
              onClick={() => {
                setWantsPassword(!wantsPassword);
                clear();
              }}
              data-testid="lock-method"
            >
              {usePassword ? "Use a counter PIN" : "Use my password"}
            </Button>
          ) : (
            <span />
          )}
          <Button variant="ghost" size="sm" loading={logout.isPending} onClick={() => logout.mutate(undefined, { onSettled: () => router.replace("/login/") })} data-testid="lock-sign-out">
            Sign out
          </Button>
        </div>
      </DialogContent>
    </Dialog>
  );
}
