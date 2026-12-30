"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { PasskeyView } from "@marunthagam/api-client";
import { Button, Callout, Card, ConfirmDialog, DataTable, Field, Input, formatDate, type TableColumn } from "@marunthagam/ui";
import { PASSKEY_LABEL_MAX, passkeyForm } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { NoWebAddressError, passkeyBridge, webauthnSupported } from "@/features/platform/webauthn";
import { problemMessage } from "@/lib/problem";
import { usePasskeys, useRegisterPasskey, useRemovePasskey } from "../queries";

/** Your own passkeys (SEC-13): add one on this device or a security key, remove one. A sign-in from a new device can ask for one (see the policy). */
export function PasskeysPanel() {
  const permissions = usePermissions();
  const canManage = permissions.has("security.passkey.manage");
  const list = usePasskeys(canManage);
  const register = useRegisterPasskey();
  const remove = useRemovePasskey();
  const [label, setLabel] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [removing, setRemoving] = useState<PasskeyView | null>(null);
  if (!canManage) return null;
  const d = list.data;
  const add = () => {
    const check = passkeyForm.safeParse({ label });
    if (!check.success) return setError(check.error.issues[0]?.message ?? "Name the passkey.");
    setError(null);
    register.mutate(label.trim(), { onSuccess: () => { toast.success("Passkey added."); setLabel(""); }, onError: (e) => setError(e instanceof NoWebAddressError ? "Set the web address of Marunthagam under Devices first: your browser asks for the passkey there." : problemMessage(e, "The passkey could not be added. Try again.")) });
  };
  const columns: TableColumn<PasskeyView>[] = [
    { key: "label", header: "Passkey", cell: (k) => k.label },
    { key: "added", header: "Added", cell: (k) => formatDate((k.createdAt ?? "").slice(0, 10)) },
    { key: "used", header: "Last used", cell: (k) => (k.lastUsedAt ? formatDate(k.lastUsedAt.slice(0, 10)) : "Not yet") },
    { key: "act", header: "", cell: (k) => <Button size="sm" variant="ghost" onClick={() => setRemoving(k)} data-testid="passkey-remove">Remove</Button> },
  ];
  return (
    <Card className="flex flex-col gap-3 p-4" data-testid="security-passkeys">
      <h2 className="text-[13px] font-medium text-ink">Your passkeys</h2>
      {d && !d.configured && <Callout tone="warning" data-testid="passkey-not-configured">Passkeys are not set up on this server yet.</Callout>}
      {d?.configured && !webauthnSupported() && <Callout tone="warning">This browser can&rsquo;t make passkeys.</Callout>}
      {register.isPending && passkeyBridge() && <Callout tone="info" action={<Button size="sm" variant="outline" onClick={() => passkeyBridge()?.cancel()}>Cancel</Button>}>Your browser has opened. Make the passkey there, then come back here.</Callout>}
      {error && <Callout tone="critical" data-testid="passkey-error">{error}</Callout>}
      {d?.configured && (
        <div className="flex flex-wrap items-end gap-2">
          <Field label="Name this passkey" hint={`Up to ${PASSKEY_LABEL_MAX} characters.`}><Input value={label} onChange={(e) => setLabel(e.target.value)} maxLength={PASSKEY_LABEL_MAX} data-testid="passkey-label" /></Field>
          <Button onClick={add} loading={register.isPending} disabled={(d.items?.length ?? 0) >= (d.max ?? 5)} data-testid="passkey-add">Add a passkey</Button>
        </div>
      )}
      {list.isError ? <Callout tone="critical">{problemMessage(list.error, "Couldn’t load your passkeys.")}</Callout> : <DataTable label="Your passkeys" rows={d?.items ?? []} getKey={(k) => k.id ?? ""} columns={columns} loading={list.isPending} emptyTitle="You have no passkey yet." data-testid="passkey-table" />}
      <ConfirmDialog open={removing !== null} onOpenChange={(o) => !o && setRemoving(null)} title="Remove this passkey?" description={`${removing?.label ?? "The passkey"} can no longer be used to sign in.`} confirmLabel="Remove" tone="destructive" pending={remove.isPending}
        onConfirm={() => removing && remove.mutate(removing.id ?? "", { onSuccess: () => { toast.success("Passkey removed."); setRemoving(null); }, onError: (e) => toast.error(problemMessage(e, "Couldn’t remove the passkey.")) })} />
    </Card>
  );
}
