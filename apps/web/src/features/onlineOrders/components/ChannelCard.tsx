"use client";

import { useState } from "react";
import type { OnlineChannel, OnlineChannels } from "@marunthagam/api-client";
import { formErrors, onlineChannelForm } from "@marunthagam/validation";
import { Badge, Button, Card, Checkbox, Input, Select } from "@marunthagam/ui";
import { toast } from "sonner";
import { problemMessage } from "@/lib/problem";
import { usePushStock, useSaveChannel } from "../queries";
import { Listings } from "./Listings";
import { NO_WEB_ADDRESS, publicWebOrigin } from "@/lib/publicAddress";

const MARKET = ["ONDC", "AMAZON", "FLIPKART", "ECOMMERCE"];
const HELP: Record<string, string> = {
  CUSTOMER_APP: "A page under your shop’s name where customers order, upload a prescription, follow and repeat orders.",
  WHATSAPP: "Messages to your WhatsApp Business number arrive here. Connect the number under Integrations first.",
  ONDC: "Your network partner sends orders with an API key and can receive your stock.",
  AMAZON: "Your seller connector sends orders with an API key and can receive your stock.",
  FLIPKART: "Your seller connector sends orders with an API key and can receive your stock.",
  ECOMMERCE: "Your online shop sends orders with an API key and can receive your stock.",
};

export function ChannelCard({ channel: c, branches, canManage }: { channel: OnlineChannel; branches: NonNullable<OnlineChannels["branches"]>; canManage: boolean }) {
  const save = useSaveChannel();
  const push = usePushStock();
  const code = c.code ?? "";
  const [form, setForm] = useState({ enabled: !!c.enabled, branchId: c.branchId ?? branches[0]?.id ?? "", rxAlways: c.rxAlways ?? true, rulesConfirmed: !!c.enabled, stockFeedUrl: c.stockFeedUrl ?? "", authHeader: c.authHeader ?? "", key: "" });
  const [errors, setErrors] = useState<Record<string, string>>({});
  const market = MARKET.includes(code);
  const web = publicWebOrigin();
  const link = c.shopKey && c.enabled && web ? `${web}/shop/?k=${c.shopKey}` : null;
  const set = (change: Partial<typeof form>) => setForm((f) => ({ ...f, ...change }));
  const submit = () => {
    const parsed = onlineChannelForm.safeParse(form);
    setErrors(parsed.success ? {} : formErrors(parsed));
    if (!parsed.success) return;
    const v = parsed.data;
    save.mutateAsync({ code, version: c.version ?? 0, body: { ...v, stockFeedUrl: v.stockFeedUrl || undefined, authHeader: v.authHeader || undefined, key: v.key || undefined } })
      .then(() => { set({ key: "" }); toast.success("Saved."); }).catch((e: unknown) => toast.error(problemMessage(e)));
  };
  const field = (name: "stockFeedUrl" | "authHeader" | "key", label: string, type = "text") => (
    <label className="flex flex-col gap-1">{label}
      <Input type={type} value={form[name]} disabled={!canManage} onChange={(e) => set({ [name]: e.target.value })} data-testid={`channel-${code}-${name}`} />
      {errors[name] && <span role="alert">{errors[name]}</span>}
    </label>
  );
  const tick = (name: "enabled" | "rxAlways" | "rulesConfirmed", label: string) => (
    <label className="flex items-start gap-2"><Checkbox checked={form[name]} disabled={!canManage} onChange={(e) => set({ [name]: e.target.checked })} data-testid={`channel-${code}-${name}`} />{label}</label>
  );
  return (
    <Card className="flex flex-col gap-3 p-4 text-[13px] text-ink-2" data-testid={`channel-${code}`}>
      <p className="flex items-center justify-between gap-2"><span className="font-medium text-ink">{c.label}</span><Badge>{c.enabled ? "On" : "Off"}</Badge></p>
      <p>{HELP[code]}</p>
      {tick("enabled", "Switched on")}
      <div className="flex flex-col gap-1">Branch that fulfils
        <Select aria-label={`Branch for ${c.label}`} value={form.branchId} onValueChange={(branchId) => set({ branchId })} options={branches.map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))} />
      </div>
      {code === "CUSTOMER_APP" && tick("rxAlways", "Ask for a prescription on every order")}
      {tick("rulesConfirmed", "I have checked that my licences and the law allow me to take medicine orders this way. Marunthagam does not decide this.")}
      {errors.rulesConfirmed && <p role="alert">{errors.rulesConfirmed}</p>}
      {market && (
        <>
          {field("stockFeedUrl", "Address that receives your stock (optional)")}
          {field("authHeader", "Header for the key")}
          {field("key", c.keySaved ? "Key (leave empty to keep)" : "Key", "password")}
          {c.lastError && <p role="alert">{c.lastError}</p>}
        </>
      )}
      {link && <p className="break-all" data-testid="shop-link">Your order page: <a className="underline" href={link} target="_blank" rel="noreferrer">{link}</a></p>}
      {c.shopKey && c.enabled && !web && <p>{NO_WEB_ADDRESS}</p>}
      {canManage && (
        <div className="flex flex-wrap gap-2">
          <Button loading={save.isPending} onClick={submit} data-testid={`channel-${code}-save`}>Save</Button>
          {market && c.enabled && c.stockFeedUrl && (
            <Button variant="outline" loading={push.isPending} onClick={() => push.mutateAsync(code).then(() => toast.success("Sent. A refusal shows on this card.")).catch((e: unknown) => toast.error(problemMessage(e)))}>Send stock now</Button>
          )}
        </div>
      )}
      {market && c.enabled && <Listings code={code} canManage={canManage} />}
    </Card>
  );
}
