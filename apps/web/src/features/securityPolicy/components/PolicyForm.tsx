"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { TenantSecurityPolicySettings } from "@marunthagam/api-client";
import { Button, Callout, Card, Checkbox, Field, Input } from "@marunthagam/ui";
import { securityPolicyForm } from "@marunthagam/validation";
import { problemMessage } from "@/lib/problem";
import { useSavePolicy } from "../queries";

/** The policy: password rules, session limits, the roles that must use a passkey (with their grace days) and counter device binding. */
export function PolicyForm({ policy }: { policy: TenantSecurityPolicySettings }) {
  const save = useSavePolicy();
  const [length, setLength] = useState(String(policy.minPasswordLength ?? 10));
  const [upper, setUpper] = useState(policy.requireUpper ?? false);
  const [lower, setLower] = useState(policy.requireLower ?? false);
  const [digit, setDigit] = useState(policy.requireDigit ?? false);
  const [symbol, setSymbol] = useState(policy.requireSymbol ?? false);
  const [idle, setIdle] = useState(String(policy.idleMinutes ?? 0));
  const [session, setSession] = useState(String(policy.sessionMaxHours ?? 0));
  const [roles, setRoles] = useState<string[]>(policy.mfaRoles ?? []);
  const [grace, setGrace] = useState(String(policy.mfaGraceDays ?? 7));
  const [bind, setBind] = useState(policy.bindCounterDevices ?? false);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const canManage = policy.canManage ?? false;
  const submit = () => {
    const found: Record<string, string> = {};
    const check = securityPolicyForm.safeParse({ minPasswordLength: length, idleMinutes: idle, sessionMaxHours: session, mfaGraceDays: grace });
    if (!check.success) check.error.issues.forEach((i) => { found[String(i.path[0])] = found[String(i.path[0])] ?? i.message; });
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    setError(null);
    save.mutate({ version: policy.version ?? undefined, body: { minPasswordLength: Number(length), requireUpper: upper, requireLower: lower, requireDigit: digit, requireSymbol: symbol, idleMinutes: Number(idle), sessionMaxHours: Number(session), mfaRoles: roles, mfaGraceDays: Number(grace), bindCounterDevices: bind } }, {
      onSuccess: () => toast.success("Policies saved."),
      onError: (e) => setError(problemMessage(e, "Couldn’t save the policies. Try again.")),
    });
  };
  const toggleRole = (code: string, on: boolean) => setRoles((cur) => (on ? [...cur, code] : cur.filter((c) => c !== code)));
  return (
    <div className="flex max-w-2xl flex-col gap-4" data-testid="sp-form">
      {error && <Callout tone="critical" data-testid="sp-error">{error}</Callout>}
      {!policy.saved && <Callout tone="info">No policy is saved yet, so the standard applies: at least {policy.standardMinLength} characters, no other password rule, no session limit.</Callout>}
      <Card className="flex flex-col gap-3 p-4">
        <h2 className="text-[13px] font-medium text-ink">Passwords</h2>
        <Field label="Minimum length" error={errors.minPasswordLength}><Input inputMode="numeric" value={length} onChange={(e) => setLength(e.target.value)} disabled={!canManage} data-testid="sp-length" /></Field>
        {[["An upper-case letter", upper, setUpper, "sp-upper"], ["A lower-case letter", lower, setLower, "sp-lower"], ["A digit", digit, setDigit, "sp-digit"], ["A symbol", symbol, setSymbol, "sp-symbol"]].map(([label, value, set, id]) => (
          <label key={String(id)} className="flex items-center gap-2 text-[13.5px] text-ink-2"><Checkbox checked={Boolean(value)} onChange={(e) => (set as (v: boolean) => void)(e.target.checked)} disabled={!canManage} data-testid={String(id)} />Require {String(label).toLowerCase()}</label>
        ))}
      </Card>
      <Card className="flex flex-col gap-3 p-4">
        <h2 className="text-[13px] font-medium text-ink">Sessions</h2>
        <Field label="Sign out after being idle (minutes)" hint="0 = no limit; otherwise 5 to 1440. Checked when the app next asks to stay signed in." error={errors.idleMinutes}><Input inputMode="numeric" value={idle} onChange={(e) => setIdle(e.target.value)} disabled={!canManage} data-testid="sp-idle" /></Field>
        <Field label="Longest a sign-in may last (hours)" hint="0 = no limit; otherwise 1 to 720." error={errors.sessionMaxHours}><Input inputMode="numeric" value={session} onChange={(e) => setSession(e.target.value)} disabled={!canManage} data-testid="sp-session" /></Field>
      </Card>
      <Card className="flex flex-col gap-3 p-4">
        <h2 className="text-[13px] font-medium text-ink">Passkeys</h2>
        {!policy.passkeysConfigured && <Callout tone="warning" data-testid="sp-passkeys-off">Passkeys are not set up on this server yet, so no role can be required to use one.</Callout>}
        <fieldset className="flex flex-col gap-2" disabled={!canManage || !policy.passkeysConfigured}>
          <legend className="mb-1 text-[13px] text-ink-2">Roles that must sign in with a passkey</legend>
          {(policy.roleOptions ?? []).map((r) => (
            <label key={r.code} className="flex items-center gap-2 text-[13.5px] text-ink-2"><Checkbox checked={roles.includes(r.code ?? "")} onChange={(e) => toggleRole(r.code ?? "", e.target.checked)} data-testid={`sp-role-${r.code}`} />{r.label}</label>
          ))}
        </fieldset>
        <Field label="Days to register a passkey after the rule starts" hint="After this, someone of that role with no passkey can only reach the security centre until they register one." error={errors.mfaGraceDays}><Input inputMode="numeric" value={grace} onChange={(e) => setGrace(e.target.value)} disabled={!canManage} data-testid="sp-grace" /></Field>
      </Card>
      <Card className="flex flex-col gap-3 p-4">
        <h2 className="text-[13px] font-medium text-ink">Counters</h2>
        <label className="flex items-center gap-2 text-[13.5px] text-ink-2"><Checkbox checked={bind} onChange={(e) => setBind(e.target.checked)} disabled={!canManage} data-testid="sp-bind" />Bills can only be posted from a registered counter device</label>
        <p className="text-[12.5px] text-ink-3">Register devices under Devices. A browser that is not a registered counter can no longer post bills while this is on.</p>
      </Card>
      {canManage && <div><Button onClick={submit} loading={save.isPending} data-testid="sp-save">Save policies</Button></div>}
    </div>
  );
}
