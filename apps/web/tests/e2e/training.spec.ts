import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Staff training (/help/training, ADM-13) on the MSW mocks. Fake data only. */
test("reads a lesson, fails and passes its quiz, finishes and gets the certificate", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/help/training/");
  await expect(page.getByRole("heading", { level: 1, name: "Staff training" })).toBeVisible();
  const right: Record<string, number[]> = { GETTING_STARTED: [2, 1, 1], COUNTER_BILLING: [2, 1, 3, 1], RETURNS: [2, 1, 3] };
  const pick = async (answers: number[]) => {
    for (const [i, a] of answers.entries()) await page.getByTestId(`question-${i + 1}`).getByRole("radio").nth(a - 1).click();
    await page.getByRole("button", { name: "Check my answers" }).click();
  };

  await page.getByTestId("lesson-GETTING_STARTED").getByRole("button").click();
  await expect(page.getByTestId("lesson-steps")).toContainText("Press Ctrl+K");
  await page.getByRole("button", { name: "Check my answers" }).click();
  await expect(page.getByTestId("lesson-quiz")).toContainText("Answer every question.");
  await pick([1, 2, 2]);
  await expect(page.getByTestId("quiz-result")).toContainText("0 of 3 right");
  await page.getByRole("button", { name: "Try the quiz again" }).click();
  await pick(right.GETTING_STARTED!);
  await expect(page.getByTestId("quiz-result")).toContainText("You passed");
  await page.getByRole("button", { name: "Done" }).click();

  for (const code of ["COUNTER_BILLING", "RETURNS"]) {
    await page.getByTestId(`lesson-${code}`).getByRole("button").click();
    await pick(right[code]!);
    await page.getByRole("button", { name: "Done" }).click();
  }
  await page.getByRole("button", { name: "Get my certificate" }).click();
  await expect(page.getByTestId("training-certificate")).toContainText("TRN-0001");

  await page.getByRole("tab", { name: "Staff progress" }).click();
  await expect(page.getByTestId("training-staff")).toContainText("Taking back medicines");
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
});
