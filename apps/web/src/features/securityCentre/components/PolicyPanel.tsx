"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { SecurityPolicy } from "@marunthagam/api-client";
import { Button, Callout, Card, Checkbox } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useSavePolicy } from "../queries";

/** Login protection (SEC-13): tell people and the security team about a new device or network, and ask for a passkey on a risky sign-in. The passkey check only applies to people who have a passkey, so no one is locked out. */
export function PolicyPanel({ policy }: { policy: SecurityPolicy | undefined }) {
  const save = useSavePolicy();
  const [device, setDevice] = useState(policy?.alertNewDevice ?? true);
  const [network, setNetwork] = useState(policy?.alertNewNetwork ?? true);
  const [stepUp, setStepUp] = useState(policy?.stepUpRisky ?? false);
  const [error, setError] = useState<string | null>(null);
  const canManage = policy?.canManage ?? false;
  const submit = () => {
    setError(null);
    save.mutate({ version: policy?.version ?? undefined, body: { alertNewDevice: device, alertNewNetwork: network, stepUpRisky: stepUp } }, { onSuccess: () => toast.success("Policy saved."), onError: (e) => setError(problemMessage(e, "Couldn’t save the policy.")) });
  };
  return (
    <Card className="flex flex-col gap-3 p-4" data-testid="security-policy">
      <h2 className="text-[13px] font-medium text-ink">Login protection</h2>
      {error && <Callout tone="critical" data-testid="policy-error">{error}</Callout>}
      <label className="flex items-center gap-2 text-[13.5px] text-ink-2"><Checkbox checked={device} onChange={(e) => setDevice(e.target.checked)} disabled={!canManage} data-testid="policy-device" />Tell me when someone signs in from a new device</label>
      <label className="flex items-center gap-2 text-[13.5px] text-ink-2"><Checkbox checked={network} onChange={(e) => setNetwork(e.target.checked)} disabled={!canManage} data-testid="policy-network" />Tell me when someone signs in from a new network</label>
      <label className="flex items-center gap-2 text-[13.5px] text-ink-2"><Checkbox checked={stepUp} onChange={(e) => setStepUp(e.target.checked)} disabled={!canManage || !policy?.passkeysAvailable} data-testid="policy-stepup" />Ask for a passkey when the sign-in is from a new device or network</label>
      {policy && !policy.passkeysAvailable && <p className="text-[12.5px] text-ink-3">Passkeys are not set up on this server yet, so the passkey check can&rsquo;t be switched on.</p>}
      {canManage && <div><Button onClick={submit} loading={save.isPending} data-testid="policy-save">Save</Button></div>}
    </Card>
  );
}
