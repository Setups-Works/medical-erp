import type { DownloadedFile } from "@marunthagam/api-client";
import { Directory, File, Paths } from "expo-file-system";
import { isAvailableAsync, shareAsync } from "expo-sharing";
import { Platform } from "react-native";
import { printDialog } from "./phonePrinter";

/** Files on their way to another app. They can name a customer or a patient, so none stays. */
const folder = () => new Directory(Paths.cache, "papers");

/** When a file is done with, when another person signs in, and when the app opens. */
export function clearPapers() {
  try {
    const f = folder();
    if (f.exists) f.delete();
  } catch {
    // The next moment above tries again; the phone also empties this folder itself.
  }
}

const base64 = (blob: Blob) =>
  new Promise<string>((done, failed) => {
    const reader = new FileReader();
    reader.onload = () => done(String(reader.result).split(",")[1] ?? "");
    reader.onerror = () => failed(new Error("unreadable"));
    reader.readAsDataURL(blob);
  });

/** The server's file name, without anything that could lead out of the folder. */
const fileName = (header: string | null, otherwise: string) => (/filename="?([^";]+)"?/i.exec(header ?? "")?.[1] ?? otherwise).replace(/[^\w.-]+/g, "-").replace(/^\.+/, "") || otherwise;

async function withPaper<T>(download: Promise<DownloadedFile>, otherwise: string, job: (uri: string) => Promise<T>): Promise<T> {
  const { blob, contentDisposition } = await download;
  clearPapers();
  const file = new File(folder(), fileName(contentDisposition, otherwise));
  file.create({ intermediates: true, overwrite: true });
  file.write(await base64(blob), { encoding: "base64" });
  try {
    return await job(file.uri);
  } finally {
    // Android answers while the other app is still reading, so there it goes at the next moment in clearPapers.
    if (Platform.OS === "ios") clearPapers();
  }
}

/**
 * The phone's share sheet with a PDF the server made: `sharePdf(api.download("/api/v1/sales/invoices/{id}/pdf", …), "bill.pdf")`.
 * Never draw an invoice in the app. It rejects when the server did; show `problemMessage`.
 */
export const sharePdf = (download: Promise<DownloadedFile>, otherwise: string) => share(download, otherwise, { mimeType: "application/pdf", UTI: "com.adobe.pdf" });

/** A list for a spreadsheet, such as an import's template. */
export const shareCsv = (download: Promise<DownloadedFile>, otherwise: string) => share(download, otherwise, { mimeType: "text/csv", UTI: "public.comma-separated-values-text" });

const share = (download: Promise<DownloadedFile>, otherwise: string, kind: { mimeType: string; UTI: string }) =>
  withPaper(download, otherwise, async (uri) => {
    if (!(await isAvailableAsync())) throw new Error("This phone can't share files.");
    await shareAsync(uri, kind);
  });

/** The same PDF in the phone's print dialog. False when the person closed it. */
export const printPdf = (download: Promise<DownloadedFile>, otherwise: string) => withPaper(download, otherwise, (uri) => printDialog({ uri }));
