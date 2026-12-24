"use client";

import type { AssistantHome } from "@marunthagam/api-client";
import { Button, Icon, cn } from "@marunthagam/ui";

export type Chat = NonNullable<AssistantHome["conversations"]>[number];

const DAY = 86_400_000;

/** Newest first, as the API sends them, under the headings people know from other chat apps. */
function grouped(chats: Chat[]) {
  const today = new Date().setHours(0, 0, 0, 0);
  const groups = [
    { label: "Today", from: today },
    { label: "Previous 7 days", from: today - 7 * DAY },
    { label: "Older", from: -Infinity },
  ].map((g) => ({ ...g, chats: [] as Chat[] }));
  for (const c of chats) groups.find((g) => new Date(c.updatedAt ?? 0).getTime() >= g.from)?.chats.push(c);
  return groups.filter((g) => g.chats.length > 0);
}

export function ChatList({ chats, activeId, onNew, onOpen, onRemove }: {
  chats: Chat[];
  activeId: string;
  onNew: () => void;
  onOpen: (id: string) => void;
  onRemove: (chat: Chat) => void;
}) {
  return (
    <nav aria-label="Chats" className="flex min-h-0 flex-1 flex-col gap-3">
      <Button variant="outline" className="justify-start" onClick={onNew} data-testid="assistant-new">
        <Icon name="plus" /> New chat
      </Button>
      <div className="min-h-0 flex-1 overflow-y-auto">
        {chats.length === 0 && <p className="px-2 text-[12.5px] text-ink-3">Your chats from the last 30 days show here.</p>}
        {grouped(chats).map((g) => (
          <section key={g.label} className="mb-3">
            <h2 className="px-2 pb-1 text-[12px] text-ink-3">{g.label}</h2>
            <ul>
              {g.chats.map((c) => (
                <li key={c.id} className={cn("group flex items-center rounded-tab hover:bg-hover", c.id === activeId && "bg-hover")}>
                  <Button variant="ghost" size="sm" aria-current={c.id === activeId ? "page" : undefined} onClick={() => onOpen(c.id ?? "")}
                    className="min-w-0 flex-1 justify-start text-ink">
                    <span className="truncate">{c.title || "New chat"}</span>
                  </Button>
                  <Button variant="ghost" size="sm" aria-label={`Remove chat: ${c.title ?? ""}`} onClick={() => onRemove(c)}
                    className="shrink-0 opacity-0 group-hover:opacity-100 focus-visible:opacity-100 pointer-coarse:opacity-100">
                    <Icon name="trash" />
                  </Button>
                </li>
              ))}
            </ul>
          </section>
        ))}
      </div>
    </nav>
  );
}
