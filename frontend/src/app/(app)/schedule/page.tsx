"use client";

import { useQuery } from "@tanstack/react-query";
import { useState } from "react";

import { DayPicker } from "@/components/day-picker";
import { Empty, ErrorNote, Loading, PageHeader } from "@/components/ui";
import { AppointmentDialog } from "@/features/appointment-dialog";
import { AppointmentList } from "@/features/appointment-list";
import { CallNext } from "@/features/queue";
import { DAYS } from "@/features/working-hours";
import { api, call } from "@/lib/api/client";
import type { Appointment, Doctor, ScheduleException, WorkingHours } from "@/lib/api/types";
import { today, useAppointments, useHospital, useQueue } from "@/lib/queries";
import { addDays, formatDay } from "@/lib/time";

export default function SchedulePage() {
  const hospital = useHospital();
  const profile = useQuery({ queryKey: ["doctors", "me"], queryFn: () => call<Doctor>(api.GET("/api/v1/doctors/me")) });
  const error = hospital.error ?? profile.error;
  return (
    <>
      <title>My schedule | Niva</title>
      <ErrorNote error={error} />
      {!error && (hospital.isPending || profile.isPending) && <Loading what="your schedule" />}
      {hospital.data && profile.data && <Schedule zone={hospital.data.timeZone} doctor={profile.data} />}
    </>
  );
}

function Schedule({ zone, doctor }: { zone: string; doctor: Doctor }) {
  const [day, setDay] = useState(() => today(zone));
  const [open, setOpen] = useState<Appointment>();
  const appointments = useAppointments(day, day);
  const queue = useQueue(day === today(zone));
  return (
    <>
      <PageHeader title={formatDay(day)}>
        <DayPicker day={day} today={today(zone)} onChange={setDay} />
      </PageHeader>
      <ErrorNote error={appointments.error} retry={() => void appointments.refetch()} />
      {appointments.isPending && <Loading what="appointments" />}
      {day === today(zone) && queue.data && (
        <div className="mb-4 max-w-xs">
          <CallNext doctor={doctor} tickets={[...queue.data.values()]} />
        </div>
      )}
      {appointments.data && <AppointmentList label={`My appointments on ${formatDay(day)}`} appointments={appointments.data} zone={zone} showDoctor={false} onOpen={setOpen} />}
      <Hours doctorId={doctor.id} from={today(zone)} />
      {open && <AppointmentDialog appointment={open} zone={zone} canChange={false} onClose={() => setOpen(undefined)} />}
    </>
  );
}

function Hours({ doctorId, from }: { doctorId: string; from: string }) {
  const path = { id: doctorId };
  const hours = useQuery({
    queryKey: ["availability", doctorId],
    queryFn: () => call<WorkingHours[]>(api.GET("/api/v1/doctors/{id}/availability", { params: { path } })),
  });
  const exceptions = useQuery({
    queryKey: ["exceptions", doctorId, from],
    queryFn: () => call<ScheduleException[]>(api.GET("/api/v1/doctors/{id}/exceptions", { params: { path, query: { from, to: addDays(from, 90) } } })),
  });
  return (
    <section className="mt-10 grid gap-8 lg:grid-cols-2">
      <div>
        <h2 className="mb-2">Weekly hours</h2>
        <ErrorNote error={hours.error} />
        {hours.data?.length === 0 && <Empty>No working hours are set. Ask your hospital admin to add them.</Empty>}
        <dl className="grid grid-cols-[auto_1fr] gap-x-6">
          {DAYS.map(({ value, label }) => {
            const times = hours.data?.filter((h) => h.dayOfWeek === value) ?? [];
            return times.length === 0 ? null : (
              <div key={value} className="col-span-2 grid grid-cols-subgrid border-b border-rule py-1.5">
                <dt>{label}</dt>
                <dd>{times.map((t) => `${t.startTime.slice(0, 5)} to ${t.endTime.slice(0, 5)}`).join(", ")}</dd>
              </div>
            );
          })}
        </dl>
      </div>
      <div>
        <h2 className="mb-2">Time off and extra hours</h2>
        <ErrorNote error={exceptions.error} />
        {exceptions.data?.length === 0 && <Empty>Nothing planned in the next 90 days.</Empty>}
        <ul>
          {exceptions.data?.map((exception) => (
            <li key={exception.id} className="border-b border-rule py-1.5">
              {describeException(exception)}
            </li>
          ))}
        </ul>
      </div>
    </section>
  );
}

function describeException({ kind, startDate, endDate, startTime, endTime, reason }: ScheduleException): string {
  const days = startDate === endDate ? formatDay(startDate, "short") : `${formatDay(startDate, "short")} to ${formatDay(endDate, "short")}`;
  const times = startTime && endTime ? `, ${startTime.slice(0, 5)} to ${endTime.slice(0, 5)}` : "";
  return `${kind === "TIME_OFF" ? "Off" : "Extra hours"} ${days}${times}${reason ? ` (${reason})` : ""}`;
}
