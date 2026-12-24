"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { SsoSettings } from "@marunthagam/api-client";
import { Button, Callout, Card, Checkbox, ConfirmDialog, Field, Input, PageHeader, Select, Skeleton, Textarea, formatDate } from "@marunthagam/ui";
import { ssoDomains, ssoSettingsForm } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useCreateScimToken, useRevokeScimToken, useSaveSso, useSsoRoles, useSsoSettings } from "../queries";

/**
 * Single sign-on (/admin/sso; PLT-33, PLT-34): connect the business's identity provider (OpenID Connect or SAML), require it, let people be created at first sign-in, and give the directory a token to add and
 * switch off people (SCIM). The owner can always sign in with a password. Every change is in the audit log. Needs security.sso.manage.
 */
export function SsoScreen() {
  const permissions = usePermissions();
  const canManage = permissions.has("security.sso.manage");
  const settings = useSsoSettings(canManage);
  const header = <PageHeader eyebrow="Administration" title="Single sign-on" description="Sign your staff in through your own identity provider." />;
  if (!permissions.isPending && !canManage) return <div className="flex flex-col gap-4">{header}<Callout tone="warning">Only the business owner can set up single sign-on.</Callout></div>;
  return (
    <div className="flex max-w-3xl flex-col gap-4">
      {header}
      {settings.isError && <Callout tone="critical">{problemMessage(settings.error, "Couldn’t load the settings.")}</Callout>}
      {settings.data ? <><Form key={settings.data.version ?? -1} s={settings.data} /><Addresses s={settings.data} /><Tokens s={settings.data} /></> : !settings.isError && <Skeleton className="h-64" />}
    </div>
  );
}

const PROTOCOLS = [
  { value: "OIDC", label: "OpenID Connect (Microsoft Entra ID, Google Workspace)" },
  { value: "SAML", label: "SAML 2.0" },
];

function Form({ s }: { s: SsoSettings }) {
  const save = useSaveSso();
  const roles = useSsoRoles(true);
  const [v, setV] = useState({
    protocol: (s.protocol === "SAML" ? "SAML" : "OIDC") as "OIDC" | "SAML", enabled: s.enabled ?? false, enforced: s.enforced ?? false, justInTime: s.justInTime ?? false, defaultRole: s.defaultRole ?? "",
    domains: (s.allowedDomains ?? []).join(", "), oidcIssuer: s.oidcIssuer ?? "", oidcClientId: s.oidcClientId ?? "", oidcClientSecret: "", samlEntityId: s.samlEntityId ?? "", samlSsoUrl: s.samlSsoUrl ?? "", samlCertificate: s.samlCertificate ?? "",
  });
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const set = <K extends keyof typeof v>(key: K, value: (typeof v)[K]) => setV((old) => ({ ...old, [key]: value }));
  const submit = () => {
    const check = ssoSettingsForm.safeParse(v);
    const found: Record<string, string> = {};
    if (!check.success) check.error.issues.forEach((i) => { found[String(i.path[0])] = found[String(i.path[0])] ?? i.message; });
    setErrors(found);
    setError(null);
    if (Object.keys(found).length > 0) return;
    const { domains, ...rest } = v;
    save.mutate({ version: s.version ?? undefined, body: { ...rest, defaultRole: v.defaultRole || undefined, allowedDomains: ssoDomains(domains), oidcClientSecret: v.oidcClientSecret || undefined } },
      { onSuccess: () => toast.success("Saved."), onError: (e) => setError(problemMessage(e, "Couldn’t save. Try again.")) });
  };
  const assignable = (roles.data?.roles ?? []).filter((r) => r.assignable);
  const tick = (key: "enabled" | "enforced" | "justInTime", label: string, id: string) => (
    <div>
      <label className="flex items-start gap-2 text-[13.5px] text-ink-2"><Checkbox checked={v[key]} onChange={(e) => set(key, e.target.checked)} data-testid={id} />{label}</label>
      {errors[key] && <p role="alert" className="text-[12.5px] text-critical">{errors[key]}</p>}
    </div>
  );
  return (
    <Card className="flex flex-col gap-3 p-4" data-testid="sso-form">
      {error && <Callout tone="critical">{error}</Callout>}
      <Field label="How your provider signs people in"><Select value={v.protocol} onValueChange={(x) => set("protocol", x === "SAML" ? "SAML" : "OIDC")} options={PROTOCOLS} aria-label="Protocol" /></Field>
      {v.protocol === "OIDC" ? (
        <>
          <Field label="Issuer address" error={errors.oidcIssuer}><Input value={v.oidcIssuer} onChange={(e) => set("oidcIssuer", e.target.value)} data-testid="sso-issuer" /></Field>
          <Field label="Client id" error={errors.oidcClientId}><Input value={v.oidcClientId} onChange={(e) => set("oidcClientId", e.target.value)} data-testid="sso-client-id" /></Field>
          <Field label={s.oidcSecretSet ? "Client secret (leave empty to keep the saved one)" : "Client secret"} error={errors.oidcClientSecret}><Input type="password" autoComplete="off" value={v.oidcClientSecret} onChange={(e) => set("oidcClientSecret", e.target.value)} data-testid="sso-secret" /></Field>
        </>
      ) : (
        <>
          <Field label="Provider entity id" error={errors.samlEntityId}><Input value={v.samlEntityId} onChange={(e) => set("samlEntityId", e.target.value)} data-testid="sso-entity" /></Field>
          <Field label="Provider sign-in address" error={errors.samlSsoUrl}><Input value={v.samlSsoUrl} onChange={(e) => set("samlSsoUrl", e.target.value)} data-testid="sso-url" /></Field>
          <Field label="Provider signing certificate" error={errors.samlCertificate}><Textarea rows={4} value={v.samlCertificate} onChange={(e) => set("samlCertificate", e.target.value)} data-testid="sso-certificate" /></Field>
        </>
      )}
      {tick("enabled", "Single sign-on is switched on", "sso-enabled")}
      {tick("enforced", "Require single sign-on. Passwords stop working for everyone except the business owner.", "sso-enforced")}
      {tick("justInTime", "Create a person the first time they sign in", "sso-jit")}
      <Field label="Role for people created by sign-in or by the directory" error={errors.defaultRole}>
        <Select value={v.defaultRole || undefined} onValueChange={(x) => set("defaultRole", x)} options={assignable.map((r) => ({ value: r.code ?? "", label: r.label ?? "" }))} placeholder="Choose a role" aria-label="Role for new people" />
      </Field>
      <Field label="Email domains people may be created from" error={errors.domains}><Input value={v.domains} onChange={(e) => set("domains", e.target.value)} placeholder="example.com" data-testid="sso-domains" /></Field>
      <p className="text-[12.5px] text-ink-3">People created this way have no branch yet. Give them one under Users before they start work.</p>
      <div><Button onClick={submit} loading={save.isPending} data-testid="sso-save">Save settings</Button></div>
    </Card>
  );
}

function Addresses({ s }: { s: SsoSettings }) {
  const rows: [string, string | null | undefined][] = [
    ["Sign-in link to give your staff", s.signInUrl],
    ...(s.protocol === "SAML" ? ([["Reply (ACS) address", s.samlAcsUrl], ["Our entity id and metadata", s.samlSpEntityId]] as [string, string | null | undefined][]) : ([["Redirect address", s.oidcRedirectUrl]] as [string, string | null | undefined][])),
    ["Directory (SCIM) address", s.scimBaseUrl],
  ];
  return (
    <Card className="flex flex-col gap-2 p-4" data-testid="sso-addresses">
      <h2 className="text-[13.5px] font-medium text-ink">Addresses for your provider</h2>
      <dl className="flex flex-col gap-2">{rows.filter(([, value]) => value).map(([label, value]) => <div key={label}><dt className="text-[12.5px] text-ink-3">{label}</dt><dd className="break-all font-mono text-[12.5px] text-ink">{value}</dd></div>)}</dl>
    </Card>
  );
}

function Tokens({ s }: { s: SsoSettings }) {
  const create = useCreateScimToken();
  const revoke = useRevokeScimToken();
  const [fresh, setFresh] = useState<string | null>(null);
  const [removing, setRemoving] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  return (
    <Card className="flex flex-col gap-3 p-4" data-testid="sso-tokens">
      <h2 className="text-[13.5px] font-medium text-ink">Directory provisioning (SCIM)</h2>
      <p className="text-[13px] text-ink-2">A token lets your directory add people and switch them off. It is shown once.</p>
      {error && <Callout tone="critical">{error}</Callout>}
      {fresh && <Callout tone="warning" data-testid="sso-new-token">Copy this now; it can&rsquo;t be shown again: <span className="break-all font-mono">{fresh}</span></Callout>}
      <ul className="flex flex-col gap-2">
        {(s.scimTokens ?? []).map((t) => (
          <li key={t.id} className="flex flex-wrap items-center gap-3 text-[13px] text-ink-2">
            <span className="flex-1">Created {t.createdAt ? formatDate(t.createdAt.slice(0, 10)) : ""}{t.lastUsedAt ? `, last used ${formatDate(t.lastUsedAt.slice(0, 10))}` : ", not used yet"}</span>
            <Button variant="ghost" size="sm" onClick={() => setRemoving(t.id ?? "")}>Revoke</Button>
          </li>
        ))}
      </ul>
      <div><Button variant="outline" disabled={!s.configured} loading={create.isPending} data-testid="sso-token-create" onClick={() => { setError(null); create.mutate(undefined, { onSuccess: (r) => setFresh(r.token ?? null), onError: (e) => setError(problemMessage(e, "Couldn’t create a token.")) }); }}>Create token</Button></div>
      {!s.configured && <p className="text-[12.5px] text-ink-3">Save the settings first.</p>}
      <ConfirmDialog open={removing !== null} onOpenChange={(o) => !o && setRemoving(null)} title="Revoke this token?" description="Your directory stops being able to add or switch off people with it." confirmLabel="Revoke" tone="destructive" pending={revoke.isPending}
        onConfirm={() => revoke.mutate(removing ?? "", { onSuccess: () => { setRemoving(null); setFresh(null); toast.success("Revoked."); }, onError: (e) => { setRemoving(null); setError(problemMessage(e, "Couldn’t revoke.")); } })} />
    </Card>
  );
}
