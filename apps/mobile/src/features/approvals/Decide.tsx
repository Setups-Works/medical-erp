import { zodResolver } from "@hookform/resolvers/zod";
import type { ApprovalDetail } from "@marunthagam/api-client";
import { APPROVAL_NOTE_MAX, approvalNoteForm, approvalRejectForm } from "@marunthagam/validation";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { StyleSheet, View, useWindowDimensions } from "react-native";
import { applyApiError, problemMessage } from "@/api/problem";
import { Button, Callout, Field, Input, Sheet, Text, useToast } from "@/ui";
import { LARGE_TEXT } from "@/ui/touch";
import { useAnswer } from "./queries";

const ASK = {
  reject: { title: "Reject this request?", description: "The document stays as it is. Give the reason.", label: "Reason", action: "Reject", done: "Rejected.", form: approvalRejectForm },
  cancel: { title: "Withdraw this request?", description: "Nobody needs to decide it any more.", label: "Note", action: "Withdraw", done: "Withdrawn.", form: approvalNoteForm },
} as const;

function NoteSheet({ request, answer, onClose }: { request: ApprovalDetail; answer: keyof typeof ASK; onClose: () => void }) {
  const ask = ASK[answer];
  const send = useAnswer(answer);
  const toast = useToast();
  const [problem, setProblem] = useState<string | null>(null);
  const form = useForm({ resolver: zodResolver(ask.form), defaultValues: { note: "" } });
  const submit = form.handleSubmit(async ({ note }) => {
    setProblem(null);
    try {
      await send.mutateAsync({ request, note });
      onClose();
      toast({ text: ask.done, tone: "success" });
    } catch (e) {
      setProblem(applyApiError(e, form.setError) ?? problemMessage(e, "Couldn’t save your answer."));
    }
  });
  return (
    <Sheet
      open
      onClose={onClose}
      title={ask.title}
      description={ask.description}
      footer={<Button block variant={answer === "reject" ? "destructive" : "default"} title={ask.action} loading={form.formState.isSubmitting} onPress={() => void submit()} />}
    >
      {problem ? <Callout tone="critical">{problem}</Callout> : null}
      <Controller
        control={form.control}
        name="note"
        render={({ field, fieldState }) => (
          <Field label={ask.label} required={answer === "reject"} optional={answer === "cancel"} error={fieldState.error?.message}>
            <Input ref={field.ref} value={field.value} onChangeText={field.onChange} onBlur={field.onBlur} maxLength={APPROVAL_NOTE_MAX} returnKeyType="done" onSubmitEditing={() => void submit()} />
          </Field>
        )}
      />
    </Sheet>
  );
}

/** What this person may answer to a waiting request. `withdraw`: for whoever asked, and as on the web for an approver too. */
export function Decide({ request, withdraw }: { request: ApprovalDetail; withdraw?: boolean }) {
  const approve = useAnswer("approve");
  const toast = useToast();
  const stacked = useWindowDimensions().fontScale >= LARGE_TEXT;
  const button = stacked ? undefined : styles.button;
  const [asking, setAsking] = useState<keyof typeof ASK | null>(null);
  if (request.status !== "PENDING") return null;
  const yes = async () => {
    try {
      await approve.mutateAsync({ request, note: "" });
      toast({ text: "Approved.", tone: "success" });
    } catch (e) {
      // Not in the card: when somebody else was first, the card is gone by now.
      toast({ text: problemMessage(e, "Couldn’t approve this request."), tone: "critical" });
    }
  };
  return (
    <>
      {request.canDecide ? (
        <View style={[styles.buttons, stacked && styles.stacked]}>
          <View style={button}>
            <Button block variant="outline" title="Reject" disabled={approve.isPending} onPress={() => setAsking("reject")} />
          </View>
          <View style={button}>
            <Button block icon="check" title="Approve" loading={approve.isPending} onPress={() => void yes()} />
          </View>
        </View>
      ) : (
        <Text variant="small" color="ink3">Someone else has to decide this request.</Text>
      )}
      {withdraw ? <Button block variant="ghost" title="Withdraw" disabled={approve.isPending} onPress={() => setAsking("cancel")} /> : null}
      {asking ? <NoteSheet request={request} answer={asking} onClose={() => setAsking(null)} /> : null}
    </>
  );
}

const styles = StyleSheet.create({
  buttons: { flexDirection: "row", gap: 10 },
  stacked: { flexDirection: "column" },
  button: { flex: 1 },
});
