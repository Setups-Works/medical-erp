"use client";

import { useState } from "react";
import Link from "next/link";
import type { TrainingLesson, TrainingResult } from "@marunthagam/api-client";
import { Button, Callout, ChoiceCards, Sheet } from "@marunthagam/ui";
import { trainingAnswers } from "@marunthagam/validation";
import { problemMessage } from "@/lib/problem";
import { useAnswerQuiz } from "../queries";
import { answerList } from "../utils";

/** One lesson: read the steps, answer the quiz, see why each answer is right. The server marks it. */
export function LessonSheet({ lesson, onClose }: { lesson: TrainingLesson | null; onClose: () => void }) {
  const [chosen, setChosen] = useState<Record<number, string>>({});
  const [error, setError] = useState<string | null>(null);
  const [result, setResult] = useState<TrainingResult | null>(null);
  const answer = useAnswerQuiz(lesson?.code ?? "");
  const questions = lesson?.questions ?? [];

  function submit(e: React.FormEvent) {
    e.preventDefault();
    const parsed = trainingAnswers(questions.length).safeParse(answerList(questions.length, chosen));
    if (!parsed.success) return setError("Answer every question.");
    setError(null);
    answer.mutate({ version: lesson?.version ?? 1, answers: parsed.data }, { onSuccess: setResult, onError: (err) => setError(problemMessage(err, "Couldn’t check your answers.")) });
  }

  function again() {
    setChosen({});
    setResult(null);
    setError(null);
  }

  return (
    <Sheet open={lesson !== null} onOpenChange={(o) => !o && onClose()} title={lesson?.title ?? "Lesson"} description={lesson?.summary}>
      {lesson && (
        <div className="flex flex-col gap-5">
          <ol className="flex list-decimal flex-col gap-2.5 pl-5 text-[13.5px] leading-relaxed text-ink-2" data-testid="lesson-steps">
            {(lesson.steps ?? []).map((s) => <li key={s}>{s}</li>)}
          </ol>
          <Link href={`${lesson.route}/`} className="w-fit text-[13px] text-ink underline underline-offset-2">Open the page this lesson is about</Link>
          <form className="flex flex-col gap-5 border-t border-line pt-4" noValidate onSubmit={submit} data-testid="lesson-quiz">
            <div>
              <h3 className="text-[14px] font-medium text-ink">Quiz</h3>
              <p className="text-[12.5px] text-ink-3">{`You pass with ${lesson.needed} of ${questions.length} right. You can try as often as you like.`}</p>
            </div>
            {questions.map((q, i) => {
              const no = q.no ?? i + 1;
              const mark = result?.marks?.find((m) => m.no === no);
              return (
                <div key={no} className="flex flex-col gap-2" data-testid={`question-${no}`}>
                  <p className="text-[13.5px] font-medium text-ink">{`${no}. ${q.question}`}</p>
                  <ChoiceCards
                    aria-label={q.question}
                    columns={1}
                    value={chosen[no]}
                    onValueChange={(v) => setChosen((c) => ({ ...c, [no]: v }))}
                    options={(q.options ?? []).map((label, o) => ({ value: String(o + 1), label, disabled: result !== null }))}
                  />
                  {mark && (
                    <Callout tone={mark.correct ? "success" : "warning"}>
                      {mark.correct ? "Right." : `Not right. The answer is: ${q.options?.[(mark.answer ?? 1) - 1]}.`} {mark.explanation}
                    </Callout>
                  )}
                </div>
              );
            })}
            {error && <p role="alert" className="text-[13px] text-danger">{error}</p>}
            {result ? (
              <div className="flex flex-col gap-3" aria-live="polite" data-testid="quiz-result">
                <p className="text-[13.5px] font-medium text-ink">{result.passed ? `You passed: ${result.score} of ${result.total} right.` : `${result.score} of ${result.total} right. You need ${result.needed}. Read the lesson again and retry.`}</p>
                <div className="flex flex-wrap gap-2">
                  {result.passed ? <Button type="button" onClick={onClose}>Done</Button> : <Button type="button" onClick={again}>Try the quiz again</Button>}
                </div>
              </div>
            ) : (
              <Button type="submit" className="w-fit" disabled={answer.isPending}>Check my answers</Button>
            )}
          </form>
        </div>
      )}
    </Sheet>
  );
}
