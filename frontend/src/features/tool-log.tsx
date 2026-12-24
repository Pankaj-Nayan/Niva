"use client";

import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { useState } from "react";

import { Pager } from "@/components/pager";
import { Cell, Empty, ErrorNote, Loading, Row, Table, Tag } from "@/components/ui";
import { api, call } from "@/lib/api/client";
import type { components } from "@/lib/api/schema";
import { useHospital } from "@/lib/queries";
import { formatMoment } from "@/lib/time";

type Call = components["schemas"]["AuditResponse"];
type Calls = { items: Call[]; totalPages: number; totalItems: number };

const OUTCOMES = { SUCCESS: { label: "Done", tone: "good" }, REJECTED: { label: "Refused", tone: "attention" }, ERROR: { label: "Failed", tone: "attention" } } as const;

/** What the AI receptionist asked the backend to do. Names and numbers in the arguments come masked. */
export function ToolLog() {
  const [page, setPage] = useState(0);
  const zone = useHospital().data?.timeZone;
  const calls = useQuery({
    queryKey: ["tool-log", page],
    queryFn: () => call<Calls>(api.GET("/api/v1/receptionist/audit", { params: { query: { page, size: 20 } } })),
    placeholderData: keepPreviousData,
  });
  return (
    <section aria-labelledby="tool-log" className="mb-10">
      <h2 id="tool-log" className="mb-2">
        AI tool calls
      </h2>
      <p className="mb-4 max-w-[65ch] text-ink-soft">What the AI receptionist asked Niva to look up or do, newest first. The model proposes; Niva checks every call and refuses what isn&apos;t allowed.</p>
      <ErrorNote error={calls.error} retry={() => void calls.refetch()} />
      {calls.isPending && <Loading what="the tool calls" />}
      {calls.data?.items.length === 0 && <Empty>The assistant hasn&apos;t called a tool yet.</Empty>}
      {zone && calls.data && calls.data.items.length > 0 && (
        <>
          <Table label="AI tool calls" columns={["Time", "Tool", "Outcome", "Arguments", "Took"]}>
            {calls.data.items.map((item) => (
              <Row key={item.id}>
                <Cell>{formatMoment(item.createdAt, zone)}</Cell>
                <Cell label="Tool">
                  <code>{item.tool}</code>
                </Cell>
                <Cell label="Outcome">
                  <Tag tone={OUTCOMES[item.outcome].tone}>{OUTCOMES[item.outcome].label}</Tag>
                  {item.outcome !== "SUCCESS" && item.result && <span className="block text-sm text-ink-soft">{item.result}</span>}
                </Cell>
                <Cell label="Arguments">
                  <code className="break-all text-sm">{item.arguments}</code>
                </Cell>
                <Cell label="Took">{item.durationMs} ms</Cell>
              </Row>
            ))}
          </Table>
          <Pager page={page} pages={calls.data.totalPages} onChange={setPage} />
        </>
      )}
    </section>
  );
}
