import { expect, test, type Page } from "@playwright/test";
import { OWNER, signUpThroughForm } from "./fixtures";

/** /passkey (SEC-13): the page the desktop app opens in the computer's browser, with a virtual passkey. */
const STATE = "s".repeat(32);
const link = (kind: string, options: object) => `/passkey/#${Buffer.from(JSON.stringify({ kind, port: 50123, state: STATE, options })).toString("base64url")}`;

/** Stands in for the desktop app listening on this computer. */
async function listen(page: Page): Promise<URL[]> {
  const got: URL[] = [];
  await page.route("http://127.0.0.1:50123/**", (route) => {
    got.push(new URL(route.request().url()));
    return route.fulfill({ contentType: "text/html", body: "Done." });
  });
  return got;
}
const answerOf = (url: URL) => JSON.parse(Buffer.from(url.searchParams.get("answer")!, "base64url").toString()) as Record<string, string>;

test.describe("passkey for the desktop app", () => {
  test("makes a passkey, then signs with it, and answers only this computer", async ({ page }) => {
    const cdp = await page.context().newCDPSession(page);
    await cdp.send("WebAuthn.enable");
    const { authenticatorId } = await cdp.send("WebAuthn.addVirtualAuthenticator", { options: { protocol: "ctap2", transport: "internal", hasResidentKey: true, hasUserVerification: true, isUserVerified: true, automaticPresenceSimulation: true } });
    const got = await listen(page);
    const user = { id: "dXNlcg", name: "owner@example.test", displayName: "Test Owner" };
    await page.goto(link("create", { challenge: "Y2hhbGxlbmdlLTE", rp: { id: "localhost", name: "Marunthagam" }, user, pubKeyCredParams: [{ type: "public-key", alg: -7 }], attestation: "none" }));
    await expect(page.getByRole("heading", { name: "Add a passkey" })).toBeVisible();
    await expect(page.getByText("If someone sent you this link, close the page.")).toBeVisible();
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
    await page.getByTestId("passkey-continue").click();
    await expect.poll(() => got.length).toBe(1);
    expect(got[0]!.searchParams.get("state")).toBe(STATE);
    expect(Object.keys(answerOf(got[0]!)).sort()).toEqual(["attestationObject", "clientDataJSON"]);

    const { credentials } = await cdp.send("WebAuthn.getCredentials", { authenticatorId });
    const id = Buffer.from(credentials[0]!.credentialId, "base64").toString("base64url");
    await page.goto("/login/");
    await page.goto(link("get", { challenge: "Y2hhbGxlbmdlLTI", rpId: "localhost", credentialIds: [id], timeoutSeconds: 60 }));
    await page.reload();
    await expect(page.getByRole("heading", { name: "Confirm it is you" })).toBeVisible();
    await page.getByTestId("passkey-continue").click();
    await expect.poll(() => got.length).toBe(2);
    const signed = answerOf(got[1]!);
    expect(signed.credentialId).toBe(id);
    expect(JSON.parse(Buffer.from(signed.clientDataJSON!, "base64url").toString())).toMatchObject({ type: "webauthn.get", challenge: "Y2hhbGxlbmdlLTI" });
  });

  test("signing in to the desktop app asks for the web address once, then for the passkey", async ({ page }) => {
    await page.addInitScript(() => {
      let web: string | null = null;
      const w = window as unknown as { meno: unknown; __answer?: (r: unknown) => void };
      w.meno = {
        app: { isDesktop: true, addresses: () => ({ web, api: "" }), setWebAddress: async (url: string) => ({ web: (web = url), api: "" }) },
        passkey: {
          ask: async () => (web ? new Promise((r) => (w.__answer = r)) : { ok: false, reason: "no-web-address" }),
          cancel: () => w.__answer?.({ ok: false, reason: "cancelled" }),
        },
      };
    });
    await signUpThroughForm(page);
    // Signed out again, and the next right password asks for a passkey.
    await page.evaluate(() => {
      const key = "meno.mock-db.v1";
      sessionStorage.setItem(key, JSON.stringify({ ...JSON.parse(sessionStorage.getItem(key) ?? "{}"), sessionUserId: null }));
      sessionStorage.setItem("meno.mock.stepUp", "1");
    });
    await page.goto("/login/");
    await page.getByTestId("login-identifier").fill(OWNER.email);
    await page.getByTestId("login-password").fill(OWNER.password);
    await page.getByTestId("login-submit").click();
    await expect(page.getByText("Enter the web address you use for Marunthagam")).toBeVisible();
    await page.getByTestId("web-address-input").fill("https://shop.example.test");
    await page.getByTestId("web-address-save").click();

    await page.getByTestId("login-submit").click();
    await page.getByTestId("passkey-waiting").getByRole("button", { name: "Cancel" }).click();
    await expect(page.getByText("The passkey check was cancelled or failed. Try again.")).toBeVisible();
    await expect(page.getByTestId("passkey-waiting")).toHaveCount(0);

    await page.getByTestId("login-submit").click();
    await expect(page.getByTestId("passkey-waiting")).toBeVisible();
    await page.evaluate(() => (window as unknown as { __answer: (r: unknown) => void }).__answer({ ok: true, answer: { credentialId: "a", clientDataJSON: "b", authenticatorData: "c", signature: "d" } }));
    await expect(page).not.toHaveURL(/login/);
  });

  test("cancel tells the app, and a link that isn't one says so", async ({ page }) => {
    const got = await listen(page);
    await page.goto(link("get", { challenge: "eA", rpId: "localhost", credentialIds: [], timeoutSeconds: 60 }));
    await page.getByTestId("passkey-cancel").click();
    await expect.poll(() => got[0]?.searchParams.get("cancelled")).toBe("1");
    await page.goto("/passkey/");
    await expect(page.getByRole("heading", { name: "Nothing to confirm" })).toBeVisible();
  });

  test("alerts while the app is closed are switched on under alert settings", async ({ page }) => {
    await page.addInitScript(() => {
      let on = false;
      (window as unknown as { meno: unknown }).meno = { closedAlerts: { get: async () => on, set: async (v: boolean) => (on = v) } };
    });
    await signUpThroughForm(page);
    await page.goto("/admin/notifications/");
    const toggle = page.getByTestId("closed-alerts-toggle");
    await expect(toggle).not.toBeChecked();
    await toggle.click();
    await expect(toggle).toBeChecked();
  });
});
