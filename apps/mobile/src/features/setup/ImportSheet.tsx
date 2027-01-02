import { type ImportJobView, type ImportTypeView, isApiError } from "@marunthagam/api-client";
import { formatCount, formatFileSize } from "@marunthagam/ui/format";
import { IMPORT_MESSAGES, importFileProblem } from "@marunthagam/validation";
import { useEffect, useRef, useState } from "react";
import { api } from "@/api/client";
import { problemMessage } from "@/api/problem";
import { shareCsv } from "@/devices/papers";
import { type PhoneFile, pickFile } from "@/devices/upload";
import { useDocumentId } from "@/offline/id";
import { Button, Callout, Card, Checkbox, Field, ListRow, Select, Sheet, Skeleton, Text } from "@/ui";
import { isWorking, useImport, useImportTypes, useImportWrite, useUpload, useWrongRows } from "./queries";

const TITLE = "Import a file";
/** Android's file managers have several names for a CSV. */
const KINDS = ["text/csv", "text/comma-separated-values", "application/vnd.ms-excel", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"];
const words = (error: unknown, otherwise: string) => (isApiError(error) && IMPORT_MESSAGES[error.code]) || problemMessage(error, otherwise);

type Props = { open: boolean; onClose: () => void; onImported: () => void };

/** The web's Import centre in short: a template, a file, what the server found, and nothing added before the person says so. */
export function ImportSheet({ open, onClose, onImported }: Props) {
  const types = useImportTypes();
  const [id, setId] = useState<string | null>(null);
  const mine = (types.data ?? []).filter((t) => t.allowed);
  if (!open) return null;
  if (id) return <Job key={id} id={id} onClose={onClose} onImported={onImported} onAnother={() => setId(null)} />;
  if (types.data && mine.length) return <Choose types={mine} onClose={onClose} onUploaded={(job) => setId(job.id)} />;
  return (
    <Sheet open onClose={onClose} title={TITLE}>
      {types.isError ? (
        <>
          <Callout tone="critical">{words(types.error, "Couldn't load what can be imported.")}</Callout>
          <Button variant="outline" title="Try again" loading={types.isFetching} onPress={() => void types.refetch()} />
        </>
      ) : types.data ? (
        <Callout>You don&apos;t have permission to import anything. Ask the business owner for access.</Callout>
      ) : (
        <Skeleton height={160} />
      )}
    </Sheet>
  );
}

function useShare() {
  const [problem, setProblem] = useState("");
  const share = (file: Parameters<typeof shareCsv>[0], name: string) => {
    setProblem("");
    shareCsv(file, name).catch((e: unknown) => setProblem(words(e, "Couldn't share the file.")));
  };
  return { problem, share };
}

function Choose({ types, onClose, onUploaded }: { types: ImportTypeView[]; onClose: () => void; onUploaded: (job: ImportJobView) => void }) {
  const upload = useUpload();
  const { id, renew } = useDocumentId();
  const template = useShare();
  const [code, setCode] = useState(types[0]!.type);
  const [file, setFile] = useState<PhoneFile | null>(null);
  const [createMissing, setCreateMissing] = useState(false);
  const [broken, setBroken] = useState(false);
  const type = types.find((t) => t.type === code) ?? types[0]!;
  const wrong = file && importFileProblem(file, type.maxFileBytes, formatFileSize);
  const pick = async () => {
    setBroken(false);
    upload.reset();
    renew();
    try {
      const chosen = await pickFile(KINDS);
      if (chosen) setFile(chosen);
    } catch {
      setBroken(true);
    }
  };
  const send = () =>
    file &&
    upload.mutate(
      { type: type.type, file, createMissing: type.canCreateMasters && createMissing, id },
      {
        onSuccess: (job) => {
          file.discard();
          onUploaded(job);
        },
      },
    );
  const needed = type.columns.filter((c) => c.required).map((c) => c.label);
  return (
    <Sheet open onClose={onClose} title={TITLE} footer={<Button size="lg" block title="Upload and check" disabled={!file || !!wrong} loading={upload.isPending} onPress={send} />}>
      <Field label="What is in the file?">
        <Select value={type.type} onValueChange={setCode} placeholder="Choose what to import" options={types.map((t) => ({ value: t.type, label: t.label }))} />
      </Field>
      <Text variant="small" color="ink3">{`CSV or Excel (.xlsx), up to ${formatFileSize(type.maxFileBytes)} and ${formatCount(type.maxRows)} rows.${needed.length ? ` Columns it must have: ${needed.join(", ")}.` : ""} The file is checked first; nothing is added until you approve.`}</Text>
      <Button variant="outline" icon="file" title="Get the template" onPress={() => template.share(api.download("/api/v1/imports/types/{type}/template", { params: { type: type.type } }), `${type.type}-template.csv`)} />
      {template.problem ? <Callout tone="critical">{template.problem}</Callout> : null}
      <Button variant="outline" icon="upload" title={file ? "Choose another file" : "Choose the file"} onPress={() => void pick()} />
      {file ? <Text>{`${file.name}, ${formatFileSize(file.size)}`}</Text> : null}
      {broken || wrong ? <Callout tone="critical">{wrong || "Couldn't open that file. Choose another one."}</Callout> : null}
      {type.canCreateMasters ? (
        <Checkbox checked={createMissing} onChange={setCreateMissing}>
          Create missing manufacturers
        </Checkbox>
      ) : null}
      {upload.isError ? <Callout tone="critical">{words(upload.error, "Couldn't upload the file. Try again.")}</Callout> : null}
    </Sheet>
  );
}

function Job({ id, onClose, onImported, onAnother }: { id: string; onClose: () => void; onImported: () => void; onAnother: () => void }) {
  const query = useImport(id);
  const write = useImportWrite(id);
  const rows = useShare();
  const job = query.data;
  const wrong = useWrongRows(id, !!job && job.errorRows > 0 && !isWorking(job.status));
  const done = job?.status === "COMPLETED";
  const told = useRef(false);
  useEffect(() => {
    if (!done || told.current) return;
    told.current = true;
    onImported();
  }, [done, onImported]);
  const ready = job?.status === "VALIDATED" && job.validRows > 0;
  const count = (n: number, one: string, many: string) => `${formatCount(n)} ${n === 1 ? one : many}`;
  const button = !job || isWorking(job.status) ? null : ready ? (
    <Button size="lg" block title={`Import ${count(job.validRows, "row", "rows")}`} loading={write.isPending && write.variables.what === "approve"} disabled={write.isPending} onPress={() => write.mutate({ what: "approve", version: job.version })} />
  ) : (
    <Button size="lg" block title={done ? "Done" : "Choose another file"} onPress={done ? onClose : onAnother} />
  );
  return (
    <Sheet open onClose={onClose} title={TITLE} description={job?.originalName} footer={button}>
      {!job ? (
        query.isError ? (
          <>
            <Callout tone="critical">{words(query.error, "Couldn't load this import.")}</Callout>
            <Button variant="outline" title="Try again" loading={query.isFetching} onPress={() => void query.refetch()} />
          </>
        ) : (
          <Skeleton height={120} />
        )
      ) : isWorking(job.status) ? (
        <Callout title={job.status === "COMMITTING" ? "Importing" : "Checking every row"}>{job.status === "COMMITTING" ? "Adding the valid rows." : "Nothing is added yet."}</Callout>
      ) : done ? (
        <Callout tone="success" title="Imported">{`${count(job.createdRows, "row was", "rows were")} added.`}</Callout>
      ) : job.status === "FAILED" ? (
        <Callout tone="critical" title="The import failed">{job.message ?? "Nothing was added. Check the file and try again."}</Callout>
      ) : (
        <Callout tone={ready ? "success" : "warning"} title={`${formatCount(job.validRows)} ready, ${formatCount(job.errorRows)} with errors`}>{ready ? "Only the ready rows are added." : "There are no valid rows to import. Fix the errors and upload the file again."}</Callout>
      )}
      {job && !done ? job.warnings.map((w) => <Callout key={w} tone="warning">{w}</Callout>) : null}
      {job?.newMasters.length && ready ? <Text variant="small" color="ink3">{`Will be created: ${job.newMasters.map((m) => m.name).join(", ")}`}</Text> : null}
      {write.isError ? <Callout tone="critical">{words(write.error, "Couldn't do that. Try again.")}</Callout> : null}
      {job && job.errorRows > 0 && !isWorking(job.status) ? (
        <>
          {wrong.data?.items.length ? (
            <Card list>
              {wrong.data.items.map((r) => (
                <ListRow key={r.rowNumber} title={`Row ${r.rowNumber}`} sub={(r.errors.length ? r.errors.map((e) => e.message) : [r.message ?? ""]).join(" ")} />
              ))}
            </Card>
          ) : null}
          <Button variant="outline" icon="file" title="Get the rows with errors" onPress={() => rows.share(api.download("/api/v1/imports/{id}/errors", { params: { id } }), "errors.csv")} />
          {rows.problem ? <Callout tone="critical">{rows.problem}</Callout> : null}
        </>
      ) : null}
      {ready ? <Button variant="ghost" title="Use another file instead" disabled={write.isPending} onPress={() => write.mutate({ what: "discard", version: job.version }, { onSuccess: onAnother })} /> : null}
    </Sheet>
  );
}
