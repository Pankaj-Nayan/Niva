"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";

import { Button, ErrorNote } from "@/components/ui";
import { api, call } from "@/lib/api/client";
import type { Doctor, QueueTicket } from "@/lib/api/types";

const LABELS = { WAITING: "waiting", CALLED: "called", DONE: "done" } as const;

export function describeTicket({ number, status }: QueueTicket): string {
  return `Token ${number}, ${LABELS[status]}`;
}

/** Who a doctor is seeing now, and a button for the next one. */
export function CallNext({ doctor, tickets }: { doctor: Doctor; tickets: QueueTicket[] }) {
  const client = useQueryClient();
  const next = useMutation({
    mutationFn: () => call<QueueTicket>(api.POST("/api/v1/queue/doctors/{doctorId}/next", { params: { path: { doctorId: doctor.id } } })),
    onSettled: () => client.invalidateQueries({ queryKey: ["queue"] }),
  });
  const called = tickets.filter((ticket) => ticket.status === "CALLED").map((ticket) => ticket.number);
  const waiting = tickets.filter((ticket) => ticket.status === "WAITING").length;
  return (
    <div className="grid gap-1">
      <div className="flex items-center justify-between gap-2">
        <p role="status" className="text-sm leading-tight">
          {called.length > 0 ? `Called: ${called.join(", ")}` : "Nobody called"}
          <br />
          <span className="text-ink-soft">{waiting} waiting</span>
        </p>
        <Button className="px-3" aria-label={`Call next patient of ${doctor.fullName}`} disabled={waiting === 0} busy={next.isPending} onClick={() => next.mutate()}>
          Call next
        </Button>
      </div>
      <ErrorNote error={next.error} />
    </div>
  );
}

/** For one patient, also a second time. */
export function CallPatient({ ticket }: { ticket: QueueTicket }) {
  const client = useQueryClient();
  const callPatient = useMutation({
    mutationFn: () => call<QueueTicket>(api.POST("/api/v1/queue/appointments/{appointmentId}/call", { params: { path: { appointmentId: ticket.appointmentId } } })),
    onSettled: () => client.invalidateQueries({ queryKey: ["queue"] }),
  });
  return (
    <>
      <Button look={ticket.status === "WAITING" ? "primary" : "plain"} busy={callPatient.isPending} onClick={() => callPatient.mutate()}>
        {ticket.status === "WAITING" ? "Call patient" : "Call again"}
      </Button>
      <ErrorNote error={callPatient.error} />
    </>
  );
}
