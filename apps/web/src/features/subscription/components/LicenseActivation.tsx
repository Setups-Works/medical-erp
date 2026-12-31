"use client";

import { useEffect, useRef, useState } from "react";
import { isApiError } from "@marunthagam/api-client";
import { Button, Callout, Field, Icon, Input, Skeleton } from "@marunthagam/ui";
import { groupLicenseKeyInput, licenseKeyMessage, parseLicenseKey } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useActivateLicense, useLicense } from "../queries";
import { KEY_NOT_ACTIVATED, retryAfterSeconds, waitText } from "../utils";
import { LicenseSummary } from "./LicenseSummary";

const ACTIVATE = "subscription.license.activate";
const VIEW = "subscription.license.view";

/** How long after the last try the key box stays quiet about a typing mistake (a key is 24 characters once typed). */
const FULL_LENGTH = 24;

type Props = {
  /** What the page offers once the license is active (the onboarding step moves on; Settings → License later may do nothing). */
  onContinue?: () => void;
  continueLabel?: string;
};

/**
 * Enter and activate a license key (LIC-03). The check character is validated here before any request, the server
 * answers every key problem with one sentence, and the key is held only in this box: never stored, logged or kept in
 * the query cache. Reusable in Settings → License.
 */
export function LicenseActivation({ onContinue, continueLabel = "Continue" }: Props) {
  const permissions = usePermissions();
  const mayView = permissions.has(VIEW);
  const mayActivate = permissions.has(ACTIVATE);
  const license = useLicense(mayView);
  const activate = useActivateLicense();
  const [value, setValue] = useState("");
  const [checked, setChecked] = useState(false);
  const [justActivated, setJustActivated] = useState(false);
  const [waitUntil, setWaitUntil] = useState(0);
  const [waiting, setWaiting] = useState(false);
  const input = useRef<HTMLInputElement>(null);

  // The button wakes up when the wait is over.
  useEffect(() => {
    if (waitUntil <= Date.now()) return;
    setWaiting(true);
    const t = setTimeout(() => setWaiting(false), waitUntil - Date.now());
    return () => clearTimeout(t);
  }, [waitUntil]);

  if (permissions.isPending || (mayView && license.isPending)) {
    return (
      <div className="flex flex-col gap-3" aria-busy="true">
        <Skeleton className="h-9" />
        <Skeleton className="h-9 w-2/3" />
      </div>
    );
  }
  if (!mayView && !mayActivate) {
    return <Callout tone="warning">Only the business owner can activate a license key. Ask the owner to do it here, or contact Marunthagam support.</Callout>;
  }
  if (license.isError) {
    return (
      <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void license.refetch()}>Try again</Button>}>
        {problemMessage(license.error, "Couldn't load your license.")}
      </Callout>
    );
  }

  const state = license.data;
  if (state?.activated) {
    return (
      <div className="flex flex-col gap-4">
        <Callout tone="success" title={justActivated ? "License activated" : "Already activated"}>
          <span data-testid="license-result" data-state={justActivated ? "activated" : "already"}>
            {justActivated ? "Your license key is active. Here is what you now have." : "This business already has an active license."}
          </span>
        </Callout>
        <LicenseSummary license={state} />
        <p className="text-[12.5px] text-ink-3">To renew, change the plan or ask about a key, contact Marunthagam support. Renewal isn&rsquo;t available here yet.</p>
        {onContinue && (
          <div>
            <Button onClick={onContinue} data-testid="license-continue">
              {continueLabel}
              <Icon name="arrow-right" />
            </Button>
          </div>
        )}
      </div>
    );
  }

  const complete = value.replace(/-/g, "").length >= FULL_LENGTH;
  const mistake = value === "" ? undefined : licenseKeyMessage(value);
  const inlineError = checked && value === "" ? "Enter your license key." : (checked || complete) && mistake ? mistake : undefined;

  const error = activate.error;
  const status = isApiError(error) ? error.status : 0;
  const wait = retryAfterSeconds(error);
  const serverMessage = !error
    ? null
    : status === 422
      ? KEY_NOT_ACTIVATED
      : status === 429
        ? wait
          ? `Too many attempts. Try again in ${waitText(wait)}.`
          : "Too many attempts. Wait a few minutes and try again."
        : status === 403
          ? "Only the business owner can activate a license key."
          : problemMessage(error, "Couldn't activate the license. Try again.");

  function submit(e: React.FormEvent) {
    e.preventDefault();
    setChecked(true);
    const parsed = parseLicenseKey(value);
    if (!parsed.ok) {
      input.current?.focus();
      return;
    }
    activate.mutate(parsed.display, {
      onSuccess: () => {
        setValue("");
        setJustActivated(true);
        activate.reset();
      },
      onError: (err) => {
        const w = retryAfterSeconds(err);
        if (w) setWaitUntil(Date.now() + w * 1000);
        else if (isApiError(err) && err.status === 429) setWaitUntil(Date.now() + 60_000);
        input.current?.focus();
        input.current?.select();
      },
    });
  }

  const blocked = waiting && waitUntil > Date.now();

  return (
    <form onSubmit={submit} noValidate className="flex flex-col gap-4" data-testid="license-form">
      {!mayActivate && <Callout tone="warning">Only the business owner can activate a license key. You can look, but not activate.</Callout>}
      <p className="text-[13.5px] text-ink-2">Enter the license key you received from Marunthagam or your partner. It starts with Marunthagam and has 20 more letters and numbers.</p>
      <Field label="License key" error={inlineError} hint="You can paste it with or without the dashes.">
        <Input
          ref={input}
          value={value}
          onChange={(e) => {
            setValue(groupLicenseKeyInput(e.target.value));
            if (activate.isError) activate.reset();
          }}
          onBlur={() => value !== "" && setChecked(true)}
          disabled={!mayActivate}
          autoComplete="off"
          autoCapitalize="characters"
          autoCorrect="off"
          spellCheck={false}
          inputMode="text"
          maxLength={40}
          placeholder="MENO-XXXXX-XXXXX-XXXXX-XXXXX"
          className="font-mono tracking-wide"
          data-testid="license-key"
        />
      </Field>
      {serverMessage && (
        <Callout tone={status === 429 ? "warning" : "critical"}>
          <span data-testid="license-error" data-code={isApiError(error) ? error.code : undefined}>
            {serverMessage}
          </span>
        </Callout>
      )}
      <div>
        <Button type="submit" loading={activate.isPending} disabled={!mayActivate || blocked} data-testid="license-activate">
          Activate license
        </Button>
      </div>
      <p className="text-[12.5px] text-ink-3">Issuing and renewing keys, and what happens when a license expires, aren&rsquo;t part of this page yet.</p>
    </form>
  );
}
