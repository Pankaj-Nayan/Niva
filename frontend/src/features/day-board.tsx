"use client";

import { useQueries } from "@tanstack/react-query";
import { useEffect, useState } from "react";

import { Empty, ErrorNote, Loading } from "@/components/ui";
import { CallNext } from "@/features/queue";
import type { Appointment, Doctor, QueueTicket, Slot } from "@/lib/api/types";
import { slotsQuery, today, useQueue } from "@/lib/queries";
import { formatMinute, formatTime, minuteOf } from "@/lib/time";

type Props = {
  day: string;
  zone: string;
  doctors: Doctor[];
  appointments: Appointment[];
  onBook: (doctor: Doctor, slot: Slot) => void;
  onOpen: (appointment: Appointment) => void;
};

/** One column per doctor on a shared time axis. Open green gaps are free and can be booked. */
export function DayBoard({ day, zone, doctors, appointments, onBook, onOpen }: Props) {
  const slots = useQueries({ queries: doctors.map((doctor) => slotsQuery(doctor.id, day)) });
  const now = useCurrentMinute(zone);
  const isToday = day === today(zone);
  const queue = useQueue(isToday);
  const tickets = [...(queue.data?.values() ?? [])];

  const loading = slots.some((query) => query.isPending);
  const failed = slots.find((query) => query.error);
  if (failed) {
    return <ErrorNote error={failed.error} retry={() => slots.forEach((query) => void query.refetch())} />;
  }
  if (loading) {
    return <Loading what="free times" />;
  }

  const visible = appointments.filter((appointment) => appointment.status !== "CANCELLED");
  const free = slots.flatMap((query) => query.data ?? []);
  const spans = [...visible, ...free].map(({ startAt, endAt }) => ({ start: minuteOf(startAt, zone), end: endMinute(startAt, endAt, zone) }));
  if (spans.length === 0) {
    return <Empty>No appointments and no free times on this day. Pick another day, or check the doctors&rsquo; working hours.</Empty>;
  }

  const first = Math.floor(Math.min(...spans.map((s) => s.start)) / 60) * 60;
  const last = Math.ceil(Math.max(...spans.map((s) => s.end)) / 60) * 60;
  // Tall enough that the shortest entry still fits one line of text.
  const scale = Math.max(1.3, 28 / Math.min(...spans.map((s) => s.end - s.start)));
  const at = (minute: number) => (minute - first) * scale;
  const hours = Array.from({ length: (last - first) / 60 + 1 }, (_, i) => first + i * 60);
  const showNow = isToday && now >= first && now <= last;

  return (
    <div className="panel overflow-x-auto" role="group" aria-label="Day board">
      <div className="flex min-w-max">
        <div aria-hidden className={`sticky left-0 z-20 w-16 shrink-0 border-r border-rule bg-[#ccf4fe] ${isToday ? "pt-31" : "pt-14"}`}>
          <div className="relative" style={{ height: at(last) }}>
            {hours.map((minute) => (
              <span key={minute} className="absolute right-2 -translate-y-1/2 text-sm text-ink-soft first:translate-y-0 last:-translate-y-full" style={{ top: at(minute) }}>
                {formatMinute(minute)}
              </span>
            ))}
          </div>
        </div>
        {doctors.map((doctor, index) => (
          <section key={doctor.id} aria-label={doctor.fullName} className="w-52 shrink-0 grow border-r border-rule last:border-r-0">
            <header className="flex h-14 flex-col justify-center border-b border-rule px-3">
              <h2 className="truncate text-base leading-tight">{doctor.fullName}</h2>
              <p className="truncate text-sm leading-tight text-ink-soft">{doctor.specialization}</p>
            </header>
            {isToday && (
              <div className="h-17 overflow-y-auto border-b border-rule px-3 py-2">
                <CallNext doctor={doctor} tickets={tickets.filter((ticket) => ticket.doctorId === doctor.id)} />
              </div>
            )}
            <div className="relative" style={{ height: at(last) }}>
              {hours.slice(1, -1).map((minute) => (
                <div key={minute} aria-hidden className="absolute inset-x-0 border-t border-rule/70" style={{ top: at(minute) }} />
              ))}
              {(slots[index]?.data ?? []).map((slot) => (
                <button
                  key={slot.startAt}
                  type="button"
                  onClick={() => onBook(doctor, slot)}
                  aria-label={`Book ${formatTime(slot.startAt, zone)} with ${doctor.fullName}`}
                  className="group absolute inset-x-1 overflow-hidden rounded-lg bg-linen px-2 text-left text-sm text-linen-deep outline-offset-0 hover:bg-linen-deep hover:text-white"
                  style={position(slot, zone, at)}
                >
                  {formatTime(slot.startAt, zone)}
                  <span className="invisible ml-2 font-medium group-hover:visible group-focus-visible:visible [@media(hover:none)]:visible">Book</span>
                </button>
              ))}
              {visible
                .filter((appointment) => appointment.doctorId === doctor.id)
                .map((appointment) => (
                  <button
                    key={appointment.id}
                    type="button"
                    onClick={() => onOpen(appointment)}
                    className={`absolute inset-x-1 overflow-hidden rounded-lg border-l-4 px-2 text-left text-sm outline-offset-0 ${BLOCKS[appointment.status]}`}
                    style={position(appointment, zone, at)}
                  >
                    {formatTime(appointment.startAt, zone)} <span className="font-medium">{appointment.patientName}</span>
                    {queue.data?.has(appointment.id) && <TokenMark ticket={queue.data.get(appointment.id)!} />}
                    {appointment.status === "NO_SHOW" && " (did not come)"}
                  </button>
                ))}
              {showNow && <div aria-hidden className="pointer-events-none absolute inset-x-0 z-10 border-t-2 border-iodine" style={{ top: at(now) }} />}
            </div>
          </section>
        ))}
      </div>
    </div>
  );
}

function TokenMark({ ticket }: { ticket: QueueTicket }) {
  return (
    <span className={`ml-2 rounded-lg px-1.5 ${ticket.status === "CALLED" ? "bg-linen-deep font-medium text-white" : "border border-current"}`}>
      <span className="sr-only">Token </span>
      {ticket.number}
      {ticket.status === "CALLED" && " called"}
    </span>
  );
}

const BLOCKS: Record<Appointment["status"], string> = {
  BOOKED: "border-accent bg-accent-tint hover:bg-accent hover:text-white",
  COMPLETED: "border-ink-soft/40 bg-paper text-ink-soft hover:border-accent",
  NO_SHOW: "border-iodine bg-iodine-tint text-iodine hover:border-ink",
  CANCELLED: "hidden",
};

function endMinute(startAt: string, endAt: string, zone: string): number {
  return minuteOf(startAt, zone) + (Date.parse(endAt) - Date.parse(startAt)) / 60_000;
}

function position({ startAt, endAt }: Slot, zone: string, at: (minute: number) => number) {
  const top = at(minuteOf(startAt, zone));
  return { top: top + 1, height: at(endMinute(startAt, endAt, zone)) - top - 2 };
}

function useCurrentMinute(zone: string): number {
  const [now, setNow] = useState(() => Date.now());
  useEffect(() => {
    const timer = setInterval(() => setNow(Date.now()), 30_000);
    return () => clearInterval(timer);
  }, []);
  return minuteOf(now, zone);
}
