"use client";

import { useRouter } from "next/navigation";
import { useKeyText, Button, Icon, Popover, PopoverContent, PopoverTrigger } from "@marunthagam/ui";
import { AccountTrigger } from "./AccountTrigger";
import { useLogout, useLogoutAll } from "@/features/auth/queries";
import { LanguagePicker } from "@/features/language/components/LanguagePicker";
import { useSessionUser } from "@/lib/session";
import { useActiveBranch } from "@/features/branches/useActiveBranch";
import { setBranchPickerOpen } from "@/stores/branchPicker";
import { counterLock } from "@/stores/counterLock";
import { isPractising } from "@/stores/practice";

/** Who is signed in, and sign out (here or everywhere). DESIGN_LANGUAGE §5 "user menu". `row` shows the name and role beside the initials. */
export function UserMenu({ row }: { row: boolean }) {
  const keyText = useKeyText();
  const user = useSessionUser();
  const logout = useLogout();
  const logoutAll = useLogoutAll();
  const router = useRouter();
  const { items: branches, branch } = useActiveBranch();
  const toLogin = { onSettled: () => router.replace("/login/") };
  const name = user?.fullName ?? user?.email ?? "Account";

  return (
    <Popover>
      <PopoverTrigger asChild>
        <AccountTrigger name={name} note={user?.roles?.join(", ").replaceAll("_", " ").toLowerCase()} row={row} data-testid="user-menu" />
      </PopoverTrigger>
      <PopoverContent className="w-[280px]">
        <div className="border-b border-line px-2.5 pt-1.5 pb-2.5">
          <p className="truncate font-medium text-ink">{name}</p>
          {user?.email && <p className="truncate text-[12.5px] text-ink-3">{user.email}</p>}
          {user?.roles?.length ? <p className="mt-0.5 text-[12px] text-ink-4">{user.roles.join(", ").toLowerCase()}</p> : null}
        </div>
        <LanguagePicker />
        <div className="flex flex-col pt-1.5">
          {branches.length > 1 && (
            <Button variant="ghost" className="justify-start" onClick={() => setBranchPickerOpen(true)} data-testid="switch-branch">
              <Icon name="store" />
              <span className="min-w-0 truncate">Switch branch{branch ? ` (${branch.name})` : ""}</span>
            </Button>
          )}
          <Button variant="ghost" className="justify-start" onClick={() => router.push("/me/shortcuts/")} data-testid="my-shortcuts-link">
            <Icon name="key" />
            Keyboard shortcuts
          </Button>
          <Button variant="ghost" className="justify-start" onClick={() => router.push("/me/counter-pin/")} data-testid="counter-pin-link">
            <Icon name="key" />
            Counter PIN
          </Button>
          {!isPractising() && (
            <Button variant="ghost" className="justify-start" onClick={() => counterLock.lock()} data-testid="lock-screen">
              <Icon name="lock" />
              {keyText("Lock screen · Ctrl+Alt+L")}
            </Button>
          )}
          <Button variant="ghost" className="justify-start" onClick={() => logout.mutate(undefined, toLogin)} loading={logout.isPending} data-testid="sign-out">
            <Icon name="log-out" />
            Sign out
          </Button>
          <Button variant="ghost" className="justify-start" onClick={() => logoutAll.mutate(undefined, toLogin)} loading={logoutAll.isPending} data-testid="sign-out-all">
            <Icon name="log-out" />
            Sign out of all devices
          </Button>
          <p className="px-2.5 pt-1 pb-1.5 text-[12px] text-ink-4">For a shared or lost computer: every browser and counter PC has to sign in again.</p>
        </div>
      </PopoverContent>
    </Popover>
  );
}
