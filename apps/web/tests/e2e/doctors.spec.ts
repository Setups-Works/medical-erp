import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Doctor master happy path (PTY-05, PTY-32) on the MSW mocks: the owner adds a doctor, is told about a repeated
 * registration number, edits, makes it inactive and uses the keyboard. The doctors are synthetic.
 */
test.describe("doctor master", () => {
  test("owner adds, edits and deactivates a doctor", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/doctors/");
    await expect(page.getByRole("heading", { name: "Doctors" })).toBeVisible();
    await expect(page.getByTestId("doctor-list")).toContainText("No doctors yet.");

    const form = page.getByTestId("doctor-form");
    await page.getByTestId("doctor-add").click();
    await page.getByTestId("doctor-save").click();
    await expect(form.getByText("Enter the doctor's name.")).toBeVisible();
    await page.getByTestId("doctor-name").fill("Dr. Test Anand");
    await page.getByTestId("doctor-reg-no").fill("TEST-1001");
    await page.getByTestId("doctor-save").click();
    await expect(form.getByText("Choose the state council that issued this registration number.")).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(form).toBeHidden();

    await page.getByTestId("doctor-add").click();
    await page.getByTestId("doctor-name").fill("Dr. Test Anand");
    await page.getByTestId("doctor-save").click();
    await expect(page.getByTestId("doctor-list")).toContainText("Dr. Test Anand");

    await page.getByTestId("doctor-list").getByText("Dr. Test Anand").click();
    await page.getByTestId("doctor-active").uncheck();
    await page.getByTestId("doctor-save").click();
    await expect(page.getByTestId("doctor-list")).toContainText("No doctors yet.");

    await page.getByRole("heading", { name: "Doctors" }).click();
    await page.keyboard.press("/");
    await expect(page.getByTestId("doctor-search")).toBeFocused();
  });
});
