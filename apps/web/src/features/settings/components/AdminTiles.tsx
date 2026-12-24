import Link from "next/link";
import { Icon } from "@marunthagam/ui";
import { ADMIN_TILES } from "../utils";

/** The admin pages the person may open (already filtered by permission), as links. */
export function AdminTiles({ tiles }: { tiles: typeof ADMIN_TILES }) {
  return (
    <ul className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3" data-testid="admin-tiles">
      {tiles.map((t) => (
        <li key={t.href}>
          <Link
            href={t.href}
            className="flex h-full items-start gap-3 rounded-card bg-raised p-4 shadow-[inset_0_0_0_1px_var(--line)] hover:bg-hover"
            data-testid={`admin-tile-${t.href.replace(/^\/|\/$/g, "").replace(/\//g, "-")}`}
          >
            <span className="mt-0.5 flex size-8 shrink-0 items-center justify-center rounded-tile bg-sunken text-ink-3">
              <Icon name={t.icon} />
            </span>
            <span className="min-w-0">
              <span className="block text-[14px] font-medium text-ink">{t.label}</span>
              <span className="mt-0.5 block text-[13px] text-ink-3">{t.description}</span>
            </span>
          </Link>
        </li>
      ))}
    </ul>
  );
}
