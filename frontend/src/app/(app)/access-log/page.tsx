"use client";

import { keepPreviousData, useQuery } from "@tanstack/react-query";
import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useState } from "react";

import { Pager } from "@/components/pager";
import { Cell, Empty, ErrorNote, Loading, PageHeader, Row, SelectField, Table } from "@/components/ui";
import { api, call } from "@/lib/api/client";
import { REVEAL_REASONS } from "@/components/reveal";
import type { AccessEntry, RevealReason, Staff } from "@/lib/api/types";
import { useHospital } from "@/lib/queries";
import { formatMoment } from "@/lib/time";

const ACTIONS: Record<AccessEntry["action"], string> = {
  VIEWED: "Viewed",
  CREATED: "Registered",
  CHANGED: "Changed",
  BOOKED: "Booked",
  MOVED: "Moved",
  CANCELLED: "Cancelled",
  COMPLETED: "Completed",
  NO_SHOW: "Marked as missed",
  CALLED: "Called from the waiting room",
  EXPORTED: "Data downloaded",
  ANONYMIZED: "Personal data deleted",
  REVEALED: "Phone or birth date shown",
  DEMO_SIGN_IN: "Demo sign-in, without a code",
};
const RECORDS: Record<AccessEntry["recordType"], string> = { PATIENT: "Patient record", APPOINTMENT: "Appointment", CONVERSATION: "AI conversation", DONOR: "Blood donor" };
const OTHERS: Record<Exclude<AccessEntry["actorType"], "STAFF">, string> = { PATIENT: "The patient, online", AI_RECEPTIONIST: "AI receptionist", SYSTEM: "Niva" };

type Entries = { items: AccessEntry[]; totalPages: number };

export default function AccessLogPage() {
  const patientId = useSearchParams().get("patient") ?? undefined;
  const [actorId, setActorId] = useState("");
  const [action, setAction] = useState<AccessEntry["action"] | "">("");
  const [reason, setReason] = useState<RevealReason | "">("");
  const [page, setPage] = useState(0);
  const zone = useHospital().data?.timeZone;
  const staff = useQuery({ queryKey: ["staff"], queryFn: () => call<Staff[]>(api.GET("/api/v1/staff")) });
  const query = { patientId, actorId: actorId || undefined, action: action || undefined, reason: reason || undefined, page, size: 50 };
  const entries = useQuery({
    queryKey: ["access-log", query],
    queryFn: () => call<Entries>(api.GET("/api/v1/access-log", { params: { query } })),
    placeholderData: keepPreviousData,
    staleTime: 0,
  });
  return (
    <>
      <title>Access log | Niva</title>
      <PageHeader title="Access log" />
      <p className="mb-6 max-w-[65ch]">Who viewed or changed patient data in the last 30 days. Viewing the same record several times within an hour is one entry; every time a phone number or birth date is shown, with the reason, is an entry of its own.</p>
      {patientId && (
        <p className="mb-5">
          Only entries about one patient.{" "}
          <Link href="/access-log" className="font-medium text-accent underline" onClick={() => setPage(0)}>
            Show all patients
          </Link>
        </p>
      )}
      <div className="mb-5 grid max-w-3xl gap-4 xs:grid-cols-3">
        <SelectField
          label="Staff member"
          name="actor"
          value={actorId}
          onChange={(event) => {
            setActorId(event.target.value);
            setPage(0);
          }}
        >
          <option value="">Everybody</option>
          {staff.data?.map(({ id, displayName }) => (
            <option key={id} value={id}>
              {displayName}
            </option>
          ))}
        </SelectField>
        <SelectField
          label="Action"
          name="action"
          value={action}
          onChange={(event) => {
            setAction(event.target.value as AccessEntry["action"] | "");
            setPage(0);
          }}
        >
          <option value="">All</option>
          {Object.entries(ACTIONS).map(([value, label]) => (
            <option key={value} value={value}>
              {label}
            </option>
          ))}
        </SelectField>
        <SelectField
          label="Reason for showing"
          name="reason"
          value={reason}
          onChange={(event) => {
            setReason(event.target.value as RevealReason | "");
            setPage(0);
          }}
        >
          <option value="">Any</option>
          {Object.entries(REVEAL_REASONS).map(([value, label]) => (
            <option key={value} value={value}>
              {label}
            </option>
          ))}
        </SelectField>
      </div>
      <ErrorNote error={entries.error ?? staff.error} retry={() => void Promise.all([entries.refetch(), staff.refetch()])} />
      {entries.isPending && <Loading what="the access log" />}
      {entries.data?.items.length === 0 && <Empty>Nothing in the last 30 days matches.</Empty>}
      {zone && entries.data && entries.data.items.length > 0 && (
        <>
          <Table label="Access log" columns={["Time", "Who", "Action", "What", "Patient"]}>
            {entries.data.items.map((entry) => (
              <Row key={entry.id}>
                <Cell>{formatMoment(entry.at, zone)}</Cell>
                <Cell label="Who">{entry.actorType === "STAFF" ? (entry.actorName ?? "Deleted account") : OTHERS[entry.actorType]}</Cell>
                <Cell label="Action">
                  {ACTIONS[entry.action]}
                  {entry.reason && <span className="block text-sm text-ink-soft">{REVEAL_REASONS[entry.reason]}</span>}
                </Cell>
                <Cell label="What">{RECORDS[entry.recordType]}</Cell>
                <Cell label="Patient">{entry.patientName ?? (entry.patientId ? "Deleted patient" : "Not linked")}</Cell>
              </Row>
            ))}
          </Table>
          <Pager page={page} pages={entries.data.totalPages} onChange={setPage} />
        </>
      )}
    </>
  );
}
