"use client";

import { Button, Callout, Checkbox, Skeleton } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useChannels, useMyChannels, useRoleChannels, useSetMyChannel, useSetRoleChannel } from "../queries";

const LIST = "flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]";
const TOGGLE = "flex min-h-8 cursor-pointer items-center gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10";

type ChannelState = { code?: string; label?: string; available?: boolean; unavailableReason?: string };

function Failed({ error, onRetry }: { error: unknown; onRetry: () => void }) {
  return (
    <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={onRetry}>Try again</Button>}>
      {problemMessage(error, "Couldn't load the channels.")}
    </Callout>
  );
}

/** One row of channel ticks. A channel that cannot send stays visible and disabled (never switched on, never faked). */
function ChannelTicks({ channels, selected, disabled, onChange, testId }: { channels: ChannelState[]; selected: string[]; disabled: boolean; onChange: (channel: string, enabled: boolean) => void; testId: string }) {
  return (
    <div className="flex flex-wrap gap-x-4 gap-y-1">
      {channels.map((c) => {
        const on = selected.includes(c.code ?? "");
        return (
          <label key={c.code} className={TOGGLE}>
            <Checkbox checked={on} disabled={disabled || (!c.available && !on)} onChange={(e) => onChange(c.code ?? "", e.target.checked)} data-testid={`${testId}-${c.code}`} />
            <span>{c.label}</span>
          </label>
        );
      })}
    </div>
  );
}

/** Says which channels can send now, and why the others cannot. Alerts always show inside Marunthagam. */
export function ChannelStatus() {
  const channels = useChannels();
  if (channels.isPending) return <Skeleton className="h-16 w-full" />;
  if (channels.isError) return <Failed error={channels.error} onRetry={() => void channels.refetch()} />;
  const list = channels.data.channels ?? [];
  return (
    <Callout tone="info">
      <p>Alerts always show inside Marunthagam. You can also send them by email, SMS or WhatsApp once that channel can send.</p>
      <ul className="mt-1" data-testid="channel-status">
        {list.map((c) => (
          <li key={c.code} data-testid={`channel-status-${c.code}`}>
            {c.label}: {c.available ? "ready" : `not ready. ${c.unavailableReason ?? ""}`}
          </li>
        ))}
      </ul>
    </Callout>
  );
}

/** Also send me each alert by these channels (my own choice). */
export function MyChannelsCard() {
  const channels = useChannels();
  const mine = useMyChannels();
  const set = useSetMyChannel();
  const list = channels.data?.channels ?? [];
  return (
    <section className="flex flex-col gap-3" aria-labelledby="my-channels-title">
      <div>
        <h2 id="my-channels-title" className="text-[14px] font-medium text-ink">
          My channels
        </h2>
        <p className="text-[12.5px] text-ink-3">Tick a channel to get that alert there too, using the email or mobile number on your profile.</p>
      </div>
      {set.isError && <Callout tone="critical">{problemMessage(set.error, "Couldn't save your choice.")}</Callout>}
      {mine.isPending || channels.isPending ? (
        <Skeleton className="h-40 w-full" />
      ) : mine.isError ? (
        <Failed error={mine.error} onRetry={() => void mine.refetch()} />
      ) : (
        <ul className={LIST}>
          {(mine.data.alerts ?? []).map((a) => (
            <li key={a.code} className="flex flex-wrap items-center justify-between gap-x-4 gap-y-1 px-4 py-2">
              <span className="text-[13.5px] text-ink">{a.label}</span>
              <ChannelTicks channels={list} selected={a.channels ?? []} disabled={set.isPending} onChange={(channel, enabled) => set.mutate({ code: a.code ?? "", channel, enabled })} testId={`my-channel-${a.code}`} />
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}

/** Which channels each role gets each alert on. Everyone with view sees it; manage changes it. */
export function RoleChannelsCard({ canManage }: { canManage: boolean }) {
  const channels = useChannels();
  const roles = useRoleChannels(true);
  const set = useSetRoleChannel();
  const list = channels.data?.channels ?? [];
  return (
    <section className="flex flex-col gap-3" aria-labelledby="role-channels-title">
      <div>
        <h2 id="role-channels-title" className="text-[14px] font-medium text-ink">
          Channels per role
        </h2>
        <p className="text-[12.5px] text-ink-3">Choose the extra channels each role gets each alert on. A person gets a channel when their own choice or any of their roles has it.</p>
      </div>
      {set.isError && <Callout tone="critical">{problemMessage(set.error, "Couldn't save the choice.")}</Callout>}
      {roles.isPending || channels.isPending ? (
        <Skeleton className="h-40 w-full" />
      ) : roles.isError ? (
        <Failed error={roles.error} onRetry={() => void roles.refetch()} />
      ) : (
        <ul className={LIST}>
          {(roles.data.alerts ?? []).map((a) => (
            <li key={a.code} className="px-4 py-3">
              <fieldset className="flex flex-col gap-1">
                <legend className="mb-1 text-[13.5px] font-medium text-ink">{a.label}</legend>
                {(a.roles ?? []).map((r) => (
                  <div key={r.role} className="flex flex-wrap items-center justify-between gap-x-4 gap-y-1">
                    <span className="text-[13px] text-ink-2">{r.role}</span>
                    <ChannelTicks channels={list} selected={r.channels ?? []} disabled={!canManage || set.isPending} onChange={(channel, enabled) => set.mutate({ role: r.role ?? "", code: a.code ?? "", channel, enabled })} testId={`role-channel-${a.code}-${r.role}`} />
                  </div>
                ))}
              </fieldset>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
