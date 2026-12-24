"use client";

import type { IfscInfo } from "@marunthagam/api-client";
import { Callout, Icon } from "@marunthagam/ui";
import { IFSC_PATTERN } from "@marunthagam/validation";
import { useIfsc } from "../queries";

/**
 * What the directory says about a typed IFSC (PLT-22, ADR-0027). `known` is the bank and branch; `typeIt` is true when
 * nobody knows the code (or the lookup failed), so the form shows its bank and branch fields. Nothing is looked up
 * until all 11 characters are there.
 */
export function useIfscLookup(typed: string | undefined) {
  const code = (typed ?? "").trim().toUpperCase();
  const complete = IFSC_PATTERN.test(code);
  const lookup = useIfsc(code, complete);
  const known: IfscInfo | undefined = complete ? (lookup.data ?? undefined) : undefined;
  return {
    known,
    looking: complete && lookup.isPending,
    failed: complete && lookup.isError,
    typeIt: complete && !lookup.isPending && !known,
  };
}

/** The line under an IFSC field: looking up, the bank and branch found, or what to do when it isn't known. */
export function IfscLookup({ lookup }: { lookup: ReturnType<typeof useIfscLookup> }) {
  const { known, looking, failed, typeIt } = lookup;
  if (looking) {
    return (
      <p className="-mt-1 flex items-center gap-1.5 text-[12.5px] text-ink-4" role="status" data-testid="ifsc-lookup">
        <Icon name="loader" className="size-3.5 animate-spin" />
        Looking up this IFSC…
      </p>
    );
  }
  if (known) {
    const place = known.address || [known.city, known.state].filter(Boolean).join(", ");
    return (
      <div className="-mt-1 flex items-start gap-1.5 text-[12.5px] text-ink-3" role="status" data-testid="ifsc-lookup">
        <Icon name="check" className="mt-0.5 size-3.5 shrink-0 text-success" />
        <div className="min-w-0">
          <p className="text-ink-2">{[known.bank, known.branch].filter(Boolean).join(", ")}</p>
          {place && <p className="break-words">{place}</p>}
        </div>
      </div>
    );
  }
  if (typeIt) {
    return (
      <Callout tone="warning">
        {failed ? "Couldn\u2019t look up this IFSC right now. Type the bank and branch." : "We don\u2019t know this IFSC. Check it, or type the bank and branch."}
      </Callout>
    );
  }
  return null;
}
