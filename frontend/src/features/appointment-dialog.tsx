"use client";

import { useMutation, useQuery } from "@tanstack/react-query";
import { useState, type ReactNode } from "react";

import { MaskedPhone } from "@/components/reveal";
import { Button, Dialog, Empty, ErrorNote, Form, Loading, Tag, text, TextField } from "@/components/ui";
import { CallPatient, describeTicket } from "@/features/queue";
import { api, call } from "@/lib/api/client";
import type { Appointment, RevealedPatient } from "@/lib/api/types";
import { useSession } from "@/lib/auth/use-session";
import { slotsQuery, today, useQueue, useRefreshAppointments } from "@/lib/queries";
import { dayOf, formatMoment, formatTime } from "@/lib/time";

export const STATUS = {
  BOOKED: { label: "Booked", tone: "active" },
  COMPLETED: { label: "Completed", tone: "good" },
  CANCELLED: { label: "Cancelled", tone: "neutral" },
  NO_SHOW: { label: "Did not come", tone: "attention" },
} as const;

const SOURCES = { STAFF: "Staff", AI_RECEPTIONIST: "AI receptionist", PATIENT: "Patient, online" } as const;

type Props = { appointment: Appointment; zone: string; canChange: boolean; onClose: () => void };

/** Details of an appointment and what can be done with it now. */
export function AppointmentDialog({ appointment, zone, canChange, onClose }: Props) {
  const [step, setStep] = useState<"details" | "move" | "cancel">("details");
  const [now] = useState(() => Date.now());
  const status = STATUS[appointment.status];
  const started = Date.parse(appointment.startAt) <= now;
  const booked = appointment.status === "BOOKED";
  const ticket = useQueue(dayOf(appointment.startAt, zone) === today(zone)).data?.get(appointment.id);
  const role = useSession().user?.role;
  const frontDesk = role === "HOSPITAL_ADMIN" || role === "RECEPTIONIST";
  return (
    <Dialog title={appointment.patientName} onClose={onClose}>
      <dl className="mb-5 grid grid-cols-[auto_1fr] gap-x-6 gap-y-1">
        <Detail name="Status">
          <Tag tone={status.tone}>{status.label}</Tag>
        </Detail>
        {ticket && <Detail name="Queue">{describeTicket(ticket)}</Detail>}
        <Detail name="Time">{formatMoment(appointment.startAt, zone)}</Detail>
        <Detail name="Doctor">
          {appointment.doctorName}, {appointment.departmentName}
        </Detail>
        {appointment.patientPhone && (
          <Detail name="Phone">
            <MaskedPhone
              masked={appointment.patientPhone}
              label={`Show the number of ${appointment.patientName}`}
              canReveal={frontDesk}
              reveal={async (reason) =>
                (await call<RevealedPatient>(api.POST("/api/v1/patients/{id}/reveal", { params: { path: { id: appointment.patientId } }, body: { reason } }))).contactPhone
              }
            />
          </Detail>
        )}
        {appointment.reason && <Detail name="Reason">{appointment.reason}</Detail>}
        {appointment.cancelReason && <Detail name="Cancelled because">{appointment.cancelReason}</Detail>}
        <Detail name="Booked by">{SOURCES[appointment.source]}</Detail>
      </dl>
      {booked && step === "details" && (
        <div className="flex flex-wrap gap-3">
          {ticket && <CallPatient ticket={ticket} />}
          {(started || ticket?.status === "CALLED") && <Finish appointment={appointment} started={started} onDone={onClose} />}
          {canChange && !started && <Button onClick={() => setStep("move")}>Move to another time</Button>}
          {canChange && (
            <Button look="danger" onClick={() => setStep("cancel")}>
              Cancel appointment
            </Button>
          )}
        </div>
      )}
      {step === "move" && <Move appointment={appointment} zone={zone} onDone={onClose} />}
      {step === "cancel" && <Cancel appointment={appointment} onDone={onClose} />}
    </Dialog>
  );
}

function Detail({ name, children }: { name: string; children: ReactNode }) {
  return (
    <>
      <dt className="text-ink-soft">{name}</dt>
      <dd className="min-w-0 break-words">{children}</dd>
    </>
  );
}

type StepProps = { appointment: Appointment; onDone: () => void };

function Finish({ appointment, started, onDone }: StepProps & { started: boolean }) {
  const refresh = useRefreshAppointments();
  const params = { path: { id: appointment.id } };
  const finish = useMutation({
    mutationFn: (came: boolean) =>
      call(came ? api.POST("/api/v1/appointments/{id}/complete", { params }) : api.POST("/api/v1/appointments/{id}/no-show", { params })),
    onSettled: refresh,
    onSuccess: onDone,
  });
  return (
    <>
      <Button look="primary" busy={finish.isPending} onClick={() => finish.mutate(true)}>
        Mark as completed
      </Button>
      {started && (
        <Button busy={finish.isPending} onClick={() => finish.mutate(false)}>
          Did not come
        </Button>
      )}
      <ErrorNote error={finish.error} />
    </>
  );
}

function Cancel({ appointment, onDone }: StepProps) {
  const refresh = useRefreshAppointments();
  const cancel = useMutation({
    mutationFn: (values: FormData) =>
      call(api.POST("/api/v1/appointments/{id}/cancel", { params: { path: { id: appointment.id } }, body: { reason: text(values, "reason") } })),
    onSettled: refresh,
    onSuccess: onDone,
  });
  return (
    <Form submit="Cancel appointment" busy={cancel.isPending} error={cancel.error} onSubmit={cancel.mutate}>
      <TextField label="Why is it cancelled?" name="reason" maxLength={200} autoFocus error={cancel.error} hint="Optional. The patient is told that the appointment is cancelled, not why." />
    </Form>
  );
}

function Move({ appointment, zone, onDone }: StepProps & { zone: string }) {
  const [day, setDay] = useState(() => dayOf(appointment.startAt, zone));
  const [startAt, setStartAt] = useState<string>();
  const slots = useQuery(slotsQuery(appointment.doctorId, day));
  const refresh = useRefreshAppointments();
  const move = useMutation({
    mutationFn: () =>
      call(api.POST("/api/v1/appointments/{id}/reschedule", { params: { path: { id: appointment.id } }, body: { startAt: startAt ?? "" } })),
    onSettled: refresh,
    onSuccess: onDone,
  });
  return (
    <Form submit={startAt ? `Move to ${formatMoment(startAt, zone)}` : "Choose a time"} disabled={!startAt} busy={move.isPending} error={move.error} onSubmit={() => move.mutate()}>
      <TextField
        label="New day"
        name="day"
        type="date"
        required
        min={today(zone)}
        value={day}
        onChange={(e) => {
          if (e.target.value) {
            setDay(e.target.value);
            setStartAt(undefined);
          }
        }}
      />
      <ErrorNote error={slots.error} />
      {slots.isPending && <Loading what="free times" />}
      {slots.data?.length === 0 && <Empty>{appointment.doctorName} has no free time on this day.</Empty>}
      <div role="group" aria-label="Free times" className="flex flex-wrap gap-2">
        {slots.data?.map((slot) => (
          <button
            key={slot.startAt}
            type="button"
            aria-pressed={slot.startAt === startAt}
            onClick={() => setStartAt(slot.startAt)}
            className="min-h-10 rounded-lg bg-linen px-3 text-linen-deep hover:bg-linen-deep hover:text-white aria-pressed:bg-linen-deep aria-pressed:text-white"
          >
            {formatTime(slot.startAt, zone)}
          </button>
        ))}
      </div>
    </Form>
  );
}
