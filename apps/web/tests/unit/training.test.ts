import { describe, expect, it } from "vitest";
import { trainingAnswers } from "@marunthagam/validation";
import { answerList } from "@/features/training/utils";

describe("training quiz answers", () => {
  it("keeps question order and refuses an open question", () => {
    expect(answerList(3, { 2: "1", 1: "3", 3: "2" })).toEqual([3, 1, 2]);
    expect(trainingAnswers(3).safeParse(answerList(3, { 1: "3", 3: "2" })).success).toBe(false);
    expect(trainingAnswers(3).safeParse([3, 1, 2]).success).toBe(true);
    expect(trainingAnswers(3).safeParse([3, 1]).success).toBe(false);
  });
});
