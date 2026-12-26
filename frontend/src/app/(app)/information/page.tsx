"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useId, useState } from "react";

import { Button, Cell, Dialog, Empty, ErrorNote, Form, Loading, PageHeader, Row, SelectField, Table, text, TextField } from "@/components/ui";
import { api, call } from "@/lib/api/client";
import { ApiError } from "@/lib/api/errors";
import type { InformationDocument, InformationSummary } from "@/lib/api/types";
import { useHospital } from "@/lib/queries";
import { formatMoment } from "@/lib/time";

const MAX_LENGTH = 8_000;

const TOPICS: Record<InformationSummary["topic"], string> = {
  TIMINGS: "Timings",
  VISITING: "Visiting rules",
  FEES: "Fees",
  OTHER: "Other",
};

export default function InformationPage() {
  const [editing, setEditing] = useState<string>();
  const zone = useHospital().data?.timeZone;
  const documents = useQuery({ queryKey: ["information"], queryFn: () => call<InformationSummary[]>(api.GET("/api/v1/information")) });
  return (
    <>
      <title>Information | Niva</title>
      <PageHeader title="Information for patients">
        <Button look="primary" onClick={() => setEditing("new")}>
          Add document
        </Button>
      </PageHeader>
      <p className="mb-6 max-w-[65ch]">The AI receptionist answers questions about the hospital only from these texts, and shows patients which one it used. If the answer isn&rsquo;t here, it promises a call back and staff get a task.</p>
      <ErrorNote error={documents.error} retry={() => void documents.refetch()} />
      {documents.isPending && <Loading what="documents" />}
      {documents.data?.length === 0 && <Empty>No documents yet. Start with opening times, visiting rules and consultation fees.</Empty>}
      {zone && documents.data && documents.data.length > 0 && (
        <Table label="Documents" columns={["Title", "Topic", "Changed", "Edit"]}>
          {documents.data.map((document) => (
            <Row key={document.id}>
              <Cell>
                <span className="font-medium">{document.title}</span>
              </Cell>
              <Cell label="Topic">{TOPICS[document.topic]}</Cell>
              <Cell label="Changed">{formatMoment(document.updatedAt, zone)}</Cell>
              <Cell>
                <Button look="quiet" aria-label={`Edit ${document.title}`} onClick={() => setEditing(document.id)}>
                  Edit
                </Button>
              </Cell>
            </Row>
          ))}
        </Table>
      )}
      {editing === "new" && <Editor onClose={() => setEditing(undefined)} />}
      {editing && editing !== "new" && <ExistingDocument id={editing} onClose={() => setEditing(undefined)} />}
    </>
  );
}

function ExistingDocument({ id, onClose }: { id: string; onClose: () => void }) {
  const document = useQuery({
    queryKey: ["information", id],
    queryFn: () => call<InformationDocument>(api.GET("/api/v1/information/{id}", { params: { path: { id } } })),
    gcTime: 0,
  });
  if (document.data) {
    return <Editor document={document.data} onClose={onClose} />;
  }
  return (
    <Dialog title="Edit document" onClose={onClose}>
      {document.error ? <ErrorNote error={document.error} retry={() => void document.refetch()} /> : <Loading what="the document" />}
    </Dialog>
  );
}

function Editor({ document, onClose }: { document?: InformationDocument; onClose: () => void }) {
  const client = useQueryClient();
  const contentId = useId();
  const [title, setTitle] = useState(document?.title ?? "");
  const [content, setContent] = useState(document?.content ?? "");
  const [problem, setProblem] = useState<string>();
  const onSuccess = async () => {
    await client.invalidateQueries({ queryKey: ["information"], exact: true });
    onClose();
  };
  const save = useMutation({
    mutationFn: (values: FormData) => {
      const body = { title: text(values, "title") ?? "", topic: values.get("topic") as InformationSummary["topic"], content };
      return call(document ? api.PUT("/api/v1/information/{id}", { params: { path: { id: document.id } }, body }) : api.POST("/api/v1/information", { body }));
    },
    onSuccess,
  });
  const remove = useMutation({
    mutationFn: (id: string) => call(api.DELETE("/api/v1/information/{id}", { params: { path: { id } } })),
    onSuccess,
  });

  async function read(file: File | undefined) {
    if (!file) {
      return;
    }
    const loaded = await readText(file);
    setProblem(typeof loaded === "string" ? undefined : loaded.problem);
    if (typeof loaded === "string") {
      setContent(loaded);
      setTitle((old) => old || file.name.replace(/\.\w+$/, ""));
    }
  }
  const contentError = save.error instanceof ApiError ? save.error.fields.content : undefined;

  return (
    <Dialog title={document ? `Edit ${document.title}` : "Add document"} onClose={onClose}>
      <Form submit={document ? "Save changes" : "Add document"} busy={save.isPending} disabled={!content.trim()} error={save.error ?? remove.error} onSubmit={save.mutate}>
        <TextField label="Title" name="title" value={title} onChange={(event) => setTitle(event.target.value)} required maxLength={150} error={save.error} hint="Patients see it as the source, for example: Visiting hours" />
        <SelectField label="Topic" name="topic" defaultValue={document?.topic ?? "OTHER"}>
          {Object.entries(TOPICS).map(([value, label]) => (
            <option key={value} value={value}>
              {label}
            </option>
          ))}
        </SelectField>
        <label className="grid gap-1">
          <span className="font-medium">Fill in from a text file (optional)</span>
          <input type="file" accept=".txt,.md,text/plain,text/markdown" onChange={(event) => void read(event.target.files?.[0])} className="file:mr-3 file:min-h-10 file:rounded-lg file:border file:border-ink-soft/40 file:bg-sheet file:px-4 file:font-medium" />
        </label>
        {problem && (
          <p role="alert" className="border-l-4 border-iodine bg-iodine-tint px-4 py-2">
            {problem}
          </p>
        )}
        <div className="grid gap-1">
          <label htmlFor={contentId} className="font-medium">
            Text
          </label>
          <textarea id={contentId} rows={10} value={content} onChange={(event) => setContent(event.target.value)} maxLength={MAX_LENGTH} required aria-describedby={`${contentId}-note`} className="w-full rounded-lg border border-ink-soft/50 bg-sheet px-3 py-2" />
          <p id={`${contentId}-note`} className={`text-sm ${contentError ? "text-iodine" : "text-ink-soft"}`}>
            {contentError ?? `Write whole sentences, one fact per line. Patients can read them. ${content.length} of ${MAX_LENGTH} characters.`}
          </p>
        </div>
      </Form>
      {document && (
        <Button look="danger" className="mt-6" busy={remove.isPending} onClick={() => remove.mutate(document.id)}>
          Delete document
        </Button>
      )}
    </Dialog>
  );
}

async function readText(file: File): Promise<string | { problem: string }> {
  if (file.size > MAX_LENGTH * 4) {
    return { problem: `The file is too long. A document can have ${MAX_LENGTH} characters, so split it by topic.` };
  }
  try {
    const content = new TextDecoder("utf-8", { fatal: true }).decode(await file.arrayBuffer()).replaceAll("\r\n", "\n");
    if (content.includes("\0")) {
      throw new TypeError("binary");
    }
    return content.length > MAX_LENGTH ? { problem: `The file has ${content.length} characters, but ${MAX_LENGTH} are allowed. Split it by topic.` } : content;
  } catch {
    return { problem: "This is not a plain text file. Copy the text from the document and paste it below." };
  }
}
