import { z } from "zod";
import { HttpError, body, route } from "@/lib/api";
import { QaSample } from "@/lib/models";
import { GETS, LISTS, qaTarget } from "@/lib/qa";
import { qaLogin } from "@/lib/qa-account";
import { type Sample, fill } from "@/lib/qa-send";

/** The request of an endpoint with real ids, versions and dates of test business A. Only reads. */
export const POST = route(async (req) => {
  const { key } = await body(req, z.object({ key: z.string().max(400) }));
  const spec = qaTarget(key).request;
  if (!spec) throw new HttpError(400, "Only endpoints can be sent from here.");
  const login = await qaLogin("A");
  const saved = (await QaSample.findOne({ key }).lean()) as Sample | null;
  return fill(spec, login, LISTS, GETS, saved).catch((e: Error) => {
    throw new HttpError(502, e.name === "TimeoutError" ? "Staging did not answer in time. Try again." : e.message);
  });
});
