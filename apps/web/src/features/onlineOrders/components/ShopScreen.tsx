"use client";

import { useState } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { formErrors, shopOrderForm } from "@marunthagam/validation";
import { Badge, Button, Callout, Card, Input, Skeleton, Textarea } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useCancelShopOrder, usePlaceOrder, useShop, useShopItems, useShopOrder } from "../shopQueries";

type CartLine = { itemId: string; name: string; qty: string };
const WORDS: Record<string, string> = { NEW: "Sent to the shop", ACCEPTED: "Accepted", READY: "Ready", DISPATCHED: "On the way", COMPLETED: "Completed", REJECTED: "Turned down", CANCELLED: "Cancelled" };

/** /shop/?k=<shop>[&o=<order>]: a customer orders from one business, follows the order and orders it again. */
export function ShopScreen() {
  const params = useSearchParams();
  const key = params.get("k") ?? "";
  const ref = params.get("o") ?? "";
  const shop = useShop(key);
  const router = useRouter();
  const [cart, setCart] = useState<CartLine[]>([]);
  const go = (order: string) => router.replace(`/shop/?k=${encodeURIComponent(key)}${order ? `&o=${order}` : ""}`);

  return (
    <main className="mx-auto flex max-w-xl flex-col gap-4 p-4 text-[13px] text-ink-2">
      {shop.isPending && key && <Skeleton className="h-24" />}
      {(!key || shop.isError) && <Callout tone="warning">This order page is not available. Please ask the shop for its link.</Callout>}
      {shop.data && (
        <>
          <header>
            <h1 className="text-xl font-semibold text-ink">{shop.data.name}</h1>
            <p>{shop.data.branch}</p>
          </header>
          {ref ? <Tracking shopKey={key} orderRef={ref} onAgain={(lines) => { setCart(lines); go(""); }} />
            : <NewOrderForm shopKey={key} rxAlways={!!shop.data.prescriptionAlways} cart={cart} setCart={setCart} onPlaced={go} />}
        </>
      )}
    </main>
  );
}

function NewOrderForm({ shopKey, rxAlways, cart, setCart, onPlaced }: { shopKey: string; rxAlways: boolean; cart: CartLine[]; setCart: (c: CartLine[]) => void; onPlaced: (ref: string) => void }) {
  const [q, setQ] = useState("");
  const [form, setForm] = useState({ name: "", phone: "", address: "", note: "" });
  const [rx, setRx] = useState<File | null>(null);
  const [errors, setErrors] = useState<Record<string, string>>({});
  // One reference per order: pressing send twice places it once, and it is how the order is followed afterwards.
  const [ref] = useState(() => crypto.randomUUID());
  const found = useShopItems(shopKey, q);
  const place = usePlaceOrder(shopKey);
  const send = () => {
    const parsed = shopOrderForm.safeParse(form);
    const problems: Record<string, string> = parsed.success ? {} : formErrors(parsed);
    if (cart.length === 0) problems.cart = "Add at least one medicine.";
    else if (cart.some((l) => !(Number(l.qty) > 0))) problems.cart = "Enter a quantity above 0.";
    setErrors(problems);
    if (!parsed.success || problems.cart) return;
    const v = parsed.data;
    place.mutate({ order: { ref, name: v.name, phone: v.phone, address: v.address || undefined, note: v.note || undefined, lines: cart.map((l) => ({ itemId: l.itemId, qty: Number(l.qty) })) }, prescription: rx }, { onSuccess: () => onPlaced(ref) });
  };
  const field = (name: keyof typeof form, label: string) => (
    <label className="flex flex-col gap-1">{label}
      <Input value={form[name]} onChange={(e) => setForm({ ...form, [name]: e.target.value })} data-testid={`shop-${name}`} />
      {errors[name] && <span role="alert">{errors[name]}</span>}
    </label>
  );
  return (
    <form className="flex flex-col gap-3" onSubmit={(e) => { e.preventDefault(); send(); }}>
      <label className="flex flex-col gap-1">Find a medicine
        <Input value={q} onChange={(e) => setQ(e.target.value)} data-testid="shop-search" />
      </label>
      {q.trim().length >= 2 && (found.data ?? []).map((p) => (
        <Card key={p.itemId} className="flex items-center justify-between gap-2 p-3">
          <span><span className="font-medium text-ink">{p.name}</span>{p.pack ? ` · ${p.pack}` : ""}{p.prescriptionNeeded ? " · prescription needed" : ""}{p.available ? "" : " · ask the shop"}</span>
          <Button type="button" size="sm" variant="outline" onClick={() => { setCart(cart.some((l) => l.itemId === p.itemId) ? cart : [...cart, { itemId: p.itemId ?? "", name: p.name ?? "", qty: "1" }]); setQ(""); }} aria-label={`Add ${p.name}`}>Add</Button>
        </Card>
      ))}
      {cart.map((l, n) => (
        <div key={l.itemId} className="flex items-center gap-2" data-testid="shop-line">
          <span className="flex-1">{l.name}</span>
          <Input className="w-20" inputMode="numeric" aria-label={`Packs of ${l.name}`} value={l.qty} onChange={(e) => setCart(cart.map((x, i) => (i === n ? { ...x, qty: e.target.value } : x)))} />
          <Button type="button" size="sm" variant="ghost" onClick={() => setCart(cart.filter((_, i) => i !== n))} aria-label={`Remove ${l.name}`}>Remove</Button>
        </div>
      ))}
      {errors.cart && <p role="alert">{errors.cart}</p>}
      <label className="flex flex-col gap-1">Prescription (photo or PDF){rxAlways ? ", needed for every order" : ""}
        <Input type="file" accept="image/jpeg,image/png,application/pdf" onChange={(e) => setRx(e.target.files?.[0] ?? null)} data-testid="shop-rx" />
      </label>
      {field("name", "Your name")}
      {field("phone", "Phone number")}
      {field("address", "Delivery address (leave empty to collect)")}
      <label className="flex flex-col gap-1">Note
        <Textarea value={form.note} maxLength={1000} onChange={(e) => setForm({ ...form, note: e.target.value })} />
      </label>
      {place.isError && <Callout tone="warning">{problemMessage(place.error)}</Callout>}
      <Button type="submit" loading={place.isPending} data-testid="shop-send">Send order</Button>
      <p>The shop checks your prescription and confirms the price. Nothing is paid here.</p>
    </form>
  );
}

function Tracking({ shopKey, orderRef, onAgain }: { shopKey: string; orderRef: string; onAgain: (lines: CartLine[]) => void }) {
  const order = useShopOrder(shopKey, orderRef);
  const cancel = useCancelShopOrder(shopKey);
  if (order.isError) return <Callout tone="warning">{problemMessage(order.error)}</Callout>;
  if (!order.data) return <Skeleton className="h-32" />;
  const o = order.data;
  return (
    <Card className="flex flex-col gap-2 p-4" data-testid="shop-tracking">
      <p><span className="font-medium text-ink">Order {o.number}</span> <Badge>{WORDS[o.status ?? ""] ?? o.status}</Badge></p>
      {o.reason && <p>{o.reason}</p>}
      {(o.lines ?? []).map((l, n) => <p key={n}>{l.name} × {l.qty ?? "?"}</p>)}
      <p>Keep this page’s address to follow your order.</p>
      {cancel.isError && <Callout tone="warning">{problemMessage(cancel.error)}</Callout>}
      <div className="flex flex-wrap gap-2">
        <Button onClick={() => onAgain((o.lines ?? []).filter((l) => l.itemId).map((l) => ({ itemId: l.itemId!, name: l.name ?? "", qty: String(l.qty ?? 1) })))}>Order again</Button>
        {o.canCancel && <Button variant="ghost" loading={cancel.isPending} onClick={() => cancel.mutate(orderRef)}>Cancel order</Button>}
      </div>
    </Card>
  );
}
