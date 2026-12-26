"use client";

import { useSearchParams } from "next/navigation";
import { useState } from "react";

import { DayPicker } from "@/components/day-picker";
import { Button, Empty, ErrorNote, Loading, PageHeader } from "@/components/ui";
import { AppointmentDialog } from "@/features/appointment-dialog";
import { AppointmentList } from "@/features/appointment-list";
import { BookingDialog } from "@/features/booking-dialog";
import { DayBoard } from "@/features/day-board";
import type { Appointment, Doctor, Slot } from "@/lib/api/types";
import { today, useAppointments, useDoctors, useHospital } from "@/lib/queries";
import { formatDay } from "@/lib/time";

export default function AppointmentsPage() {
  const hospital = useHospital();
  return (
    <>
      <title>Appointments | Niva</title>
      <ErrorNote error={hospital.error} retry={() => void hospital.refetch()} />
      {hospital.isPending && <Loading what="appointments" />}
      {hospital.data && <Day zone={hospital.data.timeZone} />}
    </>
  );
}

function Day({ zone }: { zone: string }) {
  const [day, setDay] = useState(() => today(zone));
  const [view, setView] = useState<"board" | "list">("board");
  const [booking, setBooking] = useState<{ doctor: Doctor; slot: Slot }>();
  const [open, setOpen] = useState<Appointment>();
  const toBook = useSearchParams().has("book");
  const doctors = useDoctors();
  const appointments = useAppointments(day, day);
  const error = doctors.error ?? appointments.error;

  const booked = new Set(appointments.data?.map((appointment) => appointment.doctorId));
  const shown = doctors.data?.filter((doctor) => doctor.active || booked.has(doctor.id)) ?? [];

  return (
    <>
      <PageHeader title={formatDay(day)}>
        <DayPicker day={day} today={today(zone)} onChange={setDay} />
        <Button onClick={() => setView(view === "board" ? "list" : "board")}>{view === "board" ? "Show as list" : "Show as board"}</Button>
      </PageHeader>
      {toBook && <p className="panel mb-5 px-4 py-3 font-medium">To book a visit, choose the day, then a free time in the column of the doctor.</p>}
      <ErrorNote
        error={error}
        retry={() => {
          void doctors.refetch();
          void appointments.refetch();
        }}
      />
      {!error && (doctors.isPending || appointments.isPending) && <Loading what="appointments" />}
      {doctors.data && appointments.data && (
        <>
          {shown.length === 0 && <Empty>There are no doctors yet. A hospital admin can add them under Doctors.</Empty>}
          {shown.length > 0 && view === "board" && (
            <DayBoard day={day} zone={zone} doctors={shown} appointments={appointments.data} onBook={(doctor, slot) => setBooking({ doctor, slot })} onOpen={setOpen} />
          )}
          {shown.length > 0 && view === "list" && <AppointmentList label={`Appointments on ${formatDay(day)}`} appointments={appointments.data} zone={zone} showDoctor onOpen={setOpen} />}
        </>
      )}
      {booking && <BookingDialog {...booking} zone={zone} onClose={() => setBooking(undefined)} />}
      {open && <AppointmentDialog appointment={open} zone={zone} canChange onClose={() => setOpen(undefined)} />}
    </>
  );
}
