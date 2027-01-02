import { z } from "zod";
import { HttpError, body, route } from "@/lib/api";
import { QaSample } from "@/lib/models";
import { qaTarget } from "@/lib/qa";
import { qaLogin } from "@/lib/qa-account";
import { send, toSample } from "@/lib/qa-send";

const values = z.record(z.string().max(100), z.string().max(2000).regex(/^[^\r\n]*$/, "Values must be one line."));
const schema = z.object({ key: z.string().max(400), as: z.enum(["A", "B", "none"]), path: values, query: values, headers: values, body: z.string().max(200_000), file: z.object({ name: z.string().max(200), type: z.string().max(100), data: z.string().max(7_000_000) }).optional() });

/** Sends one catalogue endpoint to staging. The address comes from the catalogue, never from the browser. */
export const POST = route(async (req) => {
  const input = await body(req, schema);
  const spec = qaTarget(input.key).request;
  if (!spec) throw new HttpError(400, "Only endpoints can be sent from here.");
  const login = input.as === "none" ? null : await qaLogin(input.as);
  const reply = await send(spec, login, input, input.file).catch((e: Error) => {
    throw new HttpError(502, e.name === "TimeoutError" ? "Staging did not answer in 25 seconds." : e.message);
  });
  // Never kept for sign-in endpoints: their bodies hold passwords and one-time codes
  if (reply.status < 300 && input.as === "A" && !spec.upload && !/password|secret|token|otp/i.test(`${spec.path}${input.body}`)) {
    const query = Object.fromEntries(Object.entries(input.query).map(([k, v]) => [k, toSample(v)]));
    await QaSample.updateOne({ key: input.key }, { $set: { body: toSample(input.body), query } }, { upsert: true });
  }
  return reply;
});
