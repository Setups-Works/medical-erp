import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Party registration links (/masters/parties/invite, PTY-33) on the MSW mocks: staff make a link (shown once, with Copy), see it
 * waiting, open it and switch it off; a link that doesn't exist shows the single "doesn't work" message on the party's page.
 * The party's submit and the staff approve / reject are covered by the API integration test (the mocks live per browser
 * page, so a second browser can't share them). Fake data only.
 */
test.describe("party registration links", () => {
  test("make a link, see it waiting, switch it off", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/parties/invite/");
    await expect(page.getByRole("heading", { level: 1, name: "Registration links" })).toBeVisible();
    await expect(page.getByText("No links yet.")).toBeVisible();

    await page.getByTestId("new-link").click();
    await page.getByTestId("link-save").click();
    await expect(page.getByTestId("link-form")).toContainText("Enter who the link is for.");
    await page.getByTestId("link-name").fill("Ravi Medicals");
    await page.getByTestId("link-save").click();
    await expect(page.getByTestId("link-value")).toHaveValue(/\/register\/\?token=/);
    await page.getByRole("button", { name: "Done" }).click();

    await expect(page.getByTestId("registration-list")).toContainText("Ravi Medicals");
    await expect(page.getByTestId("registration-list")).toContainText("Waiting for the party");
    await page.getByTestId("registration-open").click();
    await expect(page.getByTestId("registration-detail")).toContainText("For Ravi Medicals");
    await page.getByTestId("registration-revoke").click();
    await page.getByRole("button", { name: "Switch off" }).click();
    await expect(page.getByTestId("registration-detail")).toContainText("Switched off");
  });

  test("a link that doesn't exist shows one message", async ({ page }) => {
    await page.goto("/register/?token=not-a-real-token-at-all-0000");
    await expect(page.getByText("This link doesn’t work")).toBeVisible();
  });
});
