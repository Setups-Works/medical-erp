"use client";

import { ChevronDown } from "lucide-react";
import { toast } from "sonner";
import { Avatar, Button, Picker } from "@/components/ui";
import { refresh } from "@/lib/client";
import type { UserT } from "@/lib/types";
import { postQa } from "./shared";

/** Chooses who tests one target, or every target in the list (`keys`). */
export function TesterPicker({ keys, tester, users, label }: { keys: string[]; tester: string | null; users: UserT[]; label?: string }) {
  const now = users.find((u) => u.id === tester);
  async function choose(id: string) {
    try {
      await postQa({ action: "assign", keys, tester: id === "none" ? null : id });
      toast.success(id === "none" ? "No tester chosen now." : `${users.find((u) => u.id === id)?.name} is testing ${keys.length === 1 ? "this" : `these ${keys.length}`}.`);
    } catch (e) {
      toast.error(e instanceof Error ? e.message : "Couldn’t save the tester.");
    } finally {
      await refresh("/api/qa");
    }
  }
  return (
    <Picker
      label="Who is testing?"
      value={[tester ?? "none"]}
      onChange={([v]) => void choose(v)}
      options={[...users.map((u) => ({ value: u.id, label: u.name, icon: <Avatar user={u} size={20} /> })), { value: "none", label: "Nobody yet" }]}
      trigger={
        <Button disabled={keys.length === 0}>
          {label ?? (now ? <><Avatar user={now} size={18} /> {now.name}</> : "Choose tester")}
          <ChevronDown className="size-3.5 text-ink-3" />
        </Button>
      }
    />
  );
}
