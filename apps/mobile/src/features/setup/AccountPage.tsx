import { isApiError } from "@marunthagam/api-client";
import { otpCode } from "@marunthagam/validation";
import { useEffect, useState } from "react";
import { problemMessage } from "@/api/problem";
import { useSession } from "@/api/session";
import { Badge, Button, Callout, Card, Field, Input, ListRow, Text } from "@/ui";
import { useResendEmail, useSendCode, useVerification, useVerifyMobile } from "./queries";
import { StepScreen, useWay } from "./StepScreen";

const RESEND_SECONDS = 30;

/** Confirming can wait: only the email must be confirmed, and only before going live. */
export function AccountPage() {
  const { next } = useWay();
  const verification = useVerification();
  const email = useSession().person?.email;
  const done = verification.data;
  return (
    <StepScreen title="Confirm your details" sub="This keeps your account and your pharmacy's bills safe." wait={[verification]} onContinue={() => void next()}>
      <Mobile verified={!!done?.mobileVerified} />
      <Email verified={!!done?.emailVerified} email={email} />
      {done?.emailVerified ? null : (
        <Text variant="small" color="ink3">
          You can set up now; the email must be confirmed before you go live.
        </Text>
      )}
    </StepScreen>
  );
}

const State = ({ done, waiting }: { done: boolean; waiting: string }) => <Badge tint={done ? "green" : "amber"}>{done ? "Verified" : waiting}</Badge>;

function Mobile({ verified }: { verified: boolean }) {
  const send = useSendCode();
  const verify = useVerifyMobile();
  const [code, setCode] = useState("");
  const [problem, setProblem] = useState("");
  const [left, setLeft] = useState(0);
  useEffect(() => {
    if (left <= 0) return;
    const tick = setTimeout(() => setLeft(left - 1), 1000);
    return () => clearTimeout(tick);
  }, [left]);
  // The server has no SMS provider yet.
  const off = isApiError(send.error) && send.error.code === "NOTIFICATION_CHANNEL_DISABLED";
  const ask = () => {
    setCode("");
    setProblem("");
    send.mutate(undefined, { onSuccess: () => setLeft(RESEND_SECONDS) });
  };
  const check = () => {
    const wrong = otpCode.safeParse(code).error?.issues[0]?.message ?? "";
    setProblem(wrong);
    if (!wrong) verify.mutate(code, { onError: (e) => setProblem(problemMessage(e, "That code isn't right.")) });
  };
  return (
    <>
      <Card list>
        <ListRow title="Mobile number" sub={verified ? undefined : "We'll send a one-time code to the mobile you signed up with."} right={<State done={verified} waiting="Not verified" />} />
      </Card>
      {verified ? null : off ? (
        <Callout>SMS verification isn&apos;t switched on yet. You can continue; we&apos;ll ask later.</Callout>
      ) : (
        <>
          {send.isError ? <Callout tone="critical">{problemMessage(send.error, "Couldn't send the code.")}</Callout> : null}
          {send.isSuccess ? (
            <Field label="Code" hint="The 6-digit code we sent by SMS. It works for 5 minutes." error={problem}>
              <Input value={code} onChangeText={setCode} keyboardType="number-pad" maxLength={6} textContentType="oneTimeCode" autoComplete="sms-otp" action={{ title: "Verify", loading: verify.isPending, onPress: check }} />
            </Field>
          ) : null}
          <Button variant={send.isSuccess ? "ghost" : "outline"} title={!send.isSuccess ? "Send code" : left ? `Resend in ${left} s` : "Resend code"} disabled={left > 0} loading={send.isPending} onPress={ask} />
        </>
      )}
    </>
  );
}

function Email({ verified, email }: { verified: boolean; email?: string }) {
  const resend = useResendEmail();
  return (
    <>
      <Card list>
        <ListRow title="Email" sub={verified ? email : `We sent a confirmation link to ${email ?? "your email"}. It works for 24 hours.`} right={<State done={verified} waiting="Waiting" />} />
      </Card>
      {verified ? null : (
        <>
          {resend.isSuccess ? <Callout tone="success">A new link is on its way. Older links no longer work.</Callout> : null}
          {resend.isError ? <Callout tone="critical">{problemMessage(resend.error, "Couldn't send a new link.")}</Callout> : null}
          <Button variant="outline" title="Send a new link" loading={resend.isPending} onPress={() => resend.mutate()} />
        </>
      )}
    </>
  );
}
