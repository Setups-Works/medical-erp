import type { ErrorEvent, StackFrame } from "@sentry/react-native";

/** What the JavaScript engine itself says. These can only name code, never what a person typed or the server sent. */
const ENGINE_WORDS = [
  /^(undefined|null|Object|object) is not (a function|an object|iterable)$/,
  /^Cannot (read|set|delete) propert(y|ies) (?:'[\w$]{1,60}' )?of (undefined|null)$/,
  /^Property '[\w$]{1,60}' doesn't exist$/,
  /^Maximum call stack size exceeded/,
];
const REMOVED = "(removed: it may hold personal data)";

const message = (text: string | undefined) => (text && ENGINE_WORDS.some((w) => w.test(text)) ? text : REMOVED);
const className = (text: string | undefined) => (text && /^[A-Za-z_$][\w$]{0,60}$/.test(text) ? text : "Error");

/** Where in our code, without the phone's own folders, the code around it or the values in it. */
const frame = (f: StackFrame): StackFrame => ({
  filename: f.filename?.split("/").pop()?.replace(/\?.*$/, ""),
  function: f.function,
  lineno: f.lineno,
  colno: f.colno,
  in_app: f.in_app,
});
const named = (from: unknown, keys: readonly string[]) => {
  const source = (from ?? {}) as Record<string, unknown>;
  return Object.fromEntries(keys.filter((k) => typeof source[k] === "string").map((k) => [k, source[k] as string]));
};

/**
 * The only thing that leaves the phone. It is built new from a short list, so what a later library version adds stays out too: no person,
 * address, request, breadcrumb, typed text or error message of ours.
 */
export function scrub(event: ErrorEvent): ErrorEvent {
  return {
    type: undefined,
    event_id: event.event_id,
    timestamp: event.timestamp,
    platform: event.platform,
    level: event.level,
    environment: event.environment,
    release: event.release,
    dist: event.dist,
    sdk: event.sdk && { name: event.sdk.name, version: event.sdk.version },
    debug_meta: event.debug_meta, // Which bundle it was, to find the line in our source.
    exception: {
      values: event.exception?.values?.map((e) => ({
        type: className(e.type),
        value: message(e.value),
        mechanism: e.mechanism && { type: e.mechanism.type, handled: e.mechanism.handled },
        stacktrace: e.stacktrace && { frames: e.stacktrace.frames?.map(frame) },
      })),
    },
    tags: named(event.tags, ["screen"]),
    contexts: { os: named(event.contexts?.os, ["name", "version"]), device: named(event.contexts?.device, ["model", "manufacturer"]) },
  };
}
