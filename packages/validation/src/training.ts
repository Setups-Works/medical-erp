import { z } from "zod";

/** A training quiz (ADM-13): one option number, from 1, for every question. The API marks it. */
export const trainingAnswers = (questions: number) =>
  z.array(z.number({ message: "Answer every question." }).int().min(1, "Answer every question.")).length(questions, "Answer every question.");
