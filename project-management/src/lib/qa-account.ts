import { logActivity } from "./actions";
import { HttpError } from "./api";
import { QaAccount, QaSample } from "./models";
import { type Login, type Slot, qaApi, seal, setUp, signUp, unseal } from "./qa-send";

/** The two shared test businesses: everyone tests in A; B only proves that another business cannot see A. */
export async function qaLogins(): Promise<Partial<Record<Slot, Login>>> {
  const out: Partial<Record<Slot, Login>> = {};
  for (const a of await QaAccount.find({ api: qaApi() }).lean()) {
    const password = unseal(a.password);
    if (password) out[a.slot] = { email: a.email, business: a.business, password };
  }
  return out;
}

export async function qaLogin(slot: Slot): Promise<Login> {
  const login = (await qaLogins())[slot];
  if (!login) throw new HttpError(409, "Make the test business first, in How to test.");
  return login;
}

/** Makes what is missing; `again` replaces both (the old ones stay on staging, unused). */
export async function makeAccounts(again: boolean, who: { uid: string }) {
  const have = again ? {} : await qaLogins();
  const failed: string[] = [];
  // Saved requests hold ids of the business being replaced
  if (!have.A) await QaSample.deleteMany({});
  for (const slot of ["A", "B"] as const) {
    if (have[slot]) continue;
    const login = await signUp(slot).catch((e: Error) => {
      throw new HttpError(502, e.message);
    });
    // Saved before the set-up, so a slow or broken set-up never leaves an account nobody can use
    await QaAccount.updateOne({ slot }, { $set: { api: qaApi(), business: login.business, email: login.email, password: seal(login.password) } }, { upsert: true });
    failed.push(...(await setUp(login).catch((e: Error) => [e.message])));
  }
  await logActivity({ actor: who.uid, action: "made the QA test business", detail: "on staging" });
  return failed;
}
