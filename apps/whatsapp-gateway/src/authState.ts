import { BufferJSON, initAuthCreds, proto, type AuthenticationCreds, type AuthenticationState, type SignalDataTypeMap } from "baileys";
import { EncryptedStore } from "./authStore.ts";

export async function encryptedAuthState(dir: string, key: Buffer): Promise<{ state: AuthenticationState; saveCreds: () => Promise<void> }> {
  const store = new EncryptedStore(dir, key, BufferJSON);
  const creds = ((await store.read("creds")) as AuthenticationCreds | null) ?? initAuthCreds();
  return {
    saveCreds: () => store.write("creds", creds),
    state: {
      creds,
      keys: {
        get: async <T extends keyof SignalDataTypeMap>(type: T, ids: string[]) => {
          const found: Record<string, SignalDataTypeMap[T]> = {};
          await Promise.all(
            ids.map(async (id) => {
              let value = await store.read(`${type}:${id}`);
              if (type === "app-state-sync-key" && value) value = proto.Message.AppStateSyncKeyData.fromObject(value as object);
              if (value) found[id] = value as SignalDataTypeMap[T];
            }),
          );
          return found;
        },
        set: async (data) => {
          for (const [type, records] of Object.entries(data)) {
            for (const [id, value] of Object.entries(records ?? {})) {
              if (value) await store.write(`${type}:${id}`, value);
              else await store.remove(`${type}:${id}`);
            }
          }
        },
      },
    },
  };
}
