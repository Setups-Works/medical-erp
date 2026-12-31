"use client";

import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { formatMoney } from "@marunthagam/ui";
import { NAV_ITEMS } from "@/config/nav.generated";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";
import { itemHref } from "@/features/catalog/utils";
import { customerHref, supplierHref } from "@/features/party/utils";
import { salesInvoiceHref } from "@/features/sales/utils";
import { MIN_QUERY, permissionOf, type SearchHit } from "./utils";

const LIMIT = 5;

const allowed = (route: string, has: (p: string) => boolean) => {
  const p = permissionOf(NAV_ITEMS, route);
  return !!p && (p === "all" || has(p));
};

/**
 * Command search (NAV-02) beyond the menu: medicines, customers, suppliers and bills. It asks the screens' own list
 * endpoints, only those this person may open (the permission comes from the menu), so the API still decides what comes back.
 * One source failing never hides the others.
 */
export function useRecordSearch(query: string, has: (permission: string) => boolean) {
  const q = query.trim();
  return useQuery({
    queryKey: keys.search(q),
    enabled: q.length >= MIN_QUERY,
    placeholderData: keepPreviousData,
    staleTime: 15_000,
    queryFn: async (): Promise<SearchHit[]> => {
      const jobs: Promise<SearchHit[]>[] = [];
      if (allowed("/masters/items", has))
        jobs.push(
          api.get("/api/v1/items/search", { query: { q, limit: LIMIT } }).then((r) =>
            (r.items ?? []).filter((h) => h.id).map((h) => ({ key: `item:${h.id}`, kind: "item" as const, label: h.name ?? "", hint: [h.code, h.packLabel].filter(Boolean).join(" · "), href: itemHref(h.id ?? "") })),
          ),
        );
      if (allowed("/masters/customers", has))
        jobs.push(
          api.get("/api/v1/customers", { query: { q, page: 0, size: LIMIT } }).then((r) =>
            (r.items ?? []).filter((c) => c.id).map((c) => ({ key: `customer:${c.id}`, kind: "customer" as const, label: c.name ?? "", hint: [c.code, c.phone].filter(Boolean).join(" · "), href: customerHref(c.id ?? "") })),
          ),
        );
      if (allowed("/masters/suppliers", has))
        jobs.push(
          api.get("/api/v1/suppliers", { query: { q, page: 0, size: LIMIT } }).then((r) =>
            (r.items ?? []).filter((s) => s.id).map((s) => ({ key: `supplier:${s.id}`, kind: "supplier" as const, label: s.name ?? "", hint: [s.code, s.phone].filter(Boolean).join(" · "), href: supplierHref(s.id ?? "") })),
          ),
        );
      if (allowed("/sales/invoices", has))
        jobs.push(
          api.get("/api/v1/sales/invoices", { query: { q, page: 0, size: LIMIT } }).then((r) =>
            (r.items ?? []).filter((b) => b.id).map((b) => ({ key: `sales:${b.id}`, kind: "sales-bill" as const, label: b.docNo ?? "", hint: [b.customerName, b.net ? formatMoney(b.net) : ""].filter(Boolean).join(" · "), href: salesInvoiceHref(b.id ?? "") })),
          ),
        );
      if (allowed("/purchase/invoices", has))
        jobs.push(
          api.get("/api/v1/purchase-invoices", { query: { q, page: 0, size: LIMIT } }).then((r) =>
            (r.items ?? []).filter((b) => b.id).map((b) => ({ key: `purchase:${b.id}`, kind: "purchase-bill" as const, label: b.docNo ?? "", hint: [b.supplierName, b.grandTotal ? formatMoney(b.grandTotal) : ""].filter(Boolean).join(" · "), href: `/purchase/invoices/new/?id=${encodeURIComponent(b.id ?? "")}` })),
          ),
        );
      const settled = await Promise.allSettled(jobs);
      return settled.flatMap((s) => (s.status === "fulfilled" ? s.value : []));
    },
  });
}
