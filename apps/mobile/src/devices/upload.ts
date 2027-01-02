import { File } from "expo-file-system";

/** A file on the phone, ready to be sent. */
export type PhoneFile = { name: string; size: number; type: string; bytes: () => Promise<Uint8Array>; /** Call it when the file was sent: the copy on the phone goes. */ discard: () => void };

/** `name` without what a file name in an upload can't carry. */
export function phoneFile(uri: string, type: string, name?: string): PhoneFile {
  const file = new File(uri);
  return {
    name: (name ?? file.name).replace(/[^\w.-]+/g, "-"),
    size: file.size ?? 0,
    type,
    bytes: () => file.bytes(),
    discard: () => {
      try {
        file.delete();
      } catch {
        // The phone empties this folder itself.
      }
    },
  };
}

/** The phone's own file picker. Null when the person closed it. It gives a copy; the original stays where it is. */
export async function pickFile(mimeTypes: string[]): Promise<PhoneFile | null> {
  const picked = await File.pickFileAsync({ mimeTypes });
  return picked.canceled ? null : phoneFile(picked.result.uri, picked.result.type || "application/octet-stream");
}

/** A form with one file, as the server's upload endpoints take it. */
export function uploadForm(file: PhoneFile, fields: Record<string, string> = {}): FormData {
  const form = new FormData();
  for (const [name, value] of Object.entries(fields)) form.append(name, value);
  // Expo's fetch sends anything with `bytes()`; the types only know the browser's Blob.
  form.append("file", file as unknown as Blob);
  return form;
}
