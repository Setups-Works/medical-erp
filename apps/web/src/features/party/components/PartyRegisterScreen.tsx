"use client";

import { useSearchParams } from "next/navigation";
import { useState } from "react";
import { Callout, Skeleton, Wordmark } from "@marunthagam/ui";
import { isApiError } from "@marunthagam/api-client";
import { useSubmitPublicRegistration, usePublicRegistrationForm } from "../registrationQueries";
import { PartyForm } from "./PartyFormScreen";

/**
 * The page a party opens from a registration link (PTY-33, /register?token=): no sign-in, the token is the key. The party fills
 * the same details as Add customer and submits once; the business then reviews them before adding the party. A link that is
 * unknown, used, revoked or expired shows one message, so a guess learns nothing.
 */
export function PartyRegisterScreen() {
  const token = useSearchParams().get("token") ?? "";
  const form = usePublicRegistrationForm(token);
  const submit = useSubmitPublicRegistration(token);
  const [done, setDone] = useState(false);

  const body = (() => {
    if (!token || (form.isError && isApiError(form.error) && form.error.status === 404)) {
      return <Callout tone="warning" title="This link doesn’t work">It may have been used already, switched off or have expired. Ask the business that sent it for a new one.</Callout>;
    }
    if (form.isError) return <Callout tone="critical">Couldn’t open this page. Check your internet and try again.</Callout>;
    if (!form.data) return <Skeleton className="h-64 w-full" />;
    if (done) {
      return (
        <div data-testid="register-done">
          <Callout tone="success" title="Thank you">
            Your details were sent to {form.data.business}. They will check them and add you. You can close this page.
          </Callout>
        </div>
      );
    }
    return (
      <PartyForm
        mode="customer"
        options={form.data.options ?? {}}
        publicMode={{
          title: `Register with ${form.data.business}`,
          description: `Hello ${form.data.recipientName}. Fill in your business details once. ${form.data.business} will check them before adding you.`,
          submitLabel: "Send my details",
          fixedKind: form.data.kind,
          submit: async (request) => {
            await submit.mutateAsync(request);
            setDone(true);
          },
        }}
      />
    );
  })();

  return (
    <div className="min-h-dvh bg-paper">
      <header className="flex h-14 items-center px-4 sm:px-6">
        <Wordmark size={26} />
      </header>
      <main className="mx-auto w-full max-w-3xl px-4 pt-4 pb-12" data-testid="register-page">
        {body}
      </main>
    </div>
  );
}
