"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";

import { Button, Empty, ErrorNote, Form, Loading, Tag, text, TextField } from "@/components/ui";
import { RELATIONSHIPS } from "@/features/family";
import { api, call } from "@/lib/api/client";
import type { MedicinePatient, MedicineReminder } from "@/lib/api/types";
import { useHospital } from "@/lib/queries";
import { addDays, dayOf, formatDay, formatMoment } from "@/lib/time";

const MAX_TIMES = 6;

/** Doctors and nurses find a patient by phone number and enter what they told them to take. */
export function Medicines() {
  const [patient, setPatient] = useState<MedicinePatient | null>(null);
  const hospital = useHospital();
  const zone = hospital.data?.timeZone;
  return (
    <div className="grid gap-6">
      <FindPatient chosen={patient} onChoose={setPatient} />
      <ErrorNote error={hospital.error} retry={() => void hospital.refetch()} />
      {patient && zone && <PatientMedicines key={patient.id} patient={patient} zone={zone} />}
    </div>
  );
}

function FindPatient({ chosen, onChoose }: { chosen: MedicinePatient | null; onChoose: (patient: MedicinePatient) => void }) {
  const lookup = useMutation({
    mutationFn: (values: FormData) =>
      call<MedicinePatient[]>(api.POST("/api/v1/medicine-reminders/patients/lookup", { body: { phone: text(values, "phone") ?? "" } })),
  });
  const found = lookup.data;
  return (
    <section aria-labelledby="find-patient" className="grid max-w-prose gap-3">
      <h2 id="find-patient">Find the patient</h2>
      <Form submit="Find" busy={lookup.isPending} error={lookup.error} onSubmit={lookup.mutate}>
        <TextField label="Phone number" name="phone" type="tel" autoComplete="off" required maxLength={30} hint="The number the patient registered with, which also reaches their family." error={lookup.error} />
      </Form>
      {found && found.length === 0 && <Empty>Nobody is registered with this number.</Empty>}
      {found && found.length > 0 && (
        <ul aria-label="Patients with this number" className="grid gap-2">
          {found.map((one) => (
            <li key={one.id}>
              <Button look={chosen?.id === one.id ? "primary" : "plain"} aria-pressed={chosen?.id === one.id} onClick={() => onChoose(one)}>
                {one.fullName}
                {one.relationship ? ` (${RELATIONSHIPS[one.relationship]})` : ""}
              </Button>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}

function PatientMedicines({ patient, zone }: { patient: MedicinePatient; zone: string }) {
  const [today] = useState(() => dayOf(Date.now(), zone));
  const reminders = useQuery({
    queryKey: ["medicine-reminders", patient.id],
    queryFn: () => call<MedicineReminder[]>(api.GET("/api/v1/medicine-reminders", { params: { query: { patientId: patient.id } } })),
  });
  const list = reminders.data ?? [];
  return (
    <>
      <section aria-labelledby="reminders" className="grid gap-3">
        <h2 id="reminders">Medicines of {patient.fullName}</h2>
        <ErrorNote error={reminders.error} retry={() => void reminders.refetch()} />
        {reminders.isPending && <Loading what="the medicines" />}
        {reminders.isSuccess && list.length === 0 && <Empty>No medicine reminders yet.</Empty>}
        <ul aria-label="Medicine reminders" className="grid gap-3">
          {list.map((reminder) => (
            <ReminderItem key={reminder.id} reminder={reminder} zone={zone} today={today} />
          ))}
        </ul>
      </section>
      <AddReminder patient={patient} first={today} />
    </>
  );
}

function ReminderItem({ reminder, zone, today }: { reminder: MedicineReminder; zone: string; today: string }) {
  const client = useQueryClient();
  const stop = useMutation({
    mutationFn: () => call<MedicineReminder>(api.POST("/api/v1/medicine-reminders/{id}/stop", { params: { path: { id: reminder.id } } })),
    onSuccess: () => client.invalidateQueries({ queryKey: ["medicine-reminders", reminder.patientId] }),
  });
  const ended = reminder.stopped || reminder.endDate < today;
  return (
    <li className="grid gap-1 rounded-2xl border border-rule p-3" aria-label={reminder.medicine}>
      <p className="flex flex-wrap items-center gap-2">
        <span className="font-medium">{reminder.medicine}</span>
        {reminder.stopped && <Tag tone="neutral">Stopped</Tag>}
      </p>
      {reminder.instructions && <p>{reminder.instructions}</p>}
      <p className="text-ink-soft">
        At {reminder.times.join(", ")}, {formatDay(reminder.startDate, "short")} to {formatDay(reminder.endDate, "short")}
        {reminder.createdByName ? `. Entered by ${reminder.createdByName}` : ""}
      </p>
      {reminder.doses.length > 0 && (
        <details>
          <summary>
            Doses of the past week: {reminder.doses.filter((dose) => dose.takenAt).length} of {reminder.doses.length} marked as taken
          </summary>
          <ul className="mt-1 grid gap-0.5">
            {reminder.doses.map((dose) => (
              <li key={dose.dueAt}>
                {formatMoment(dose.dueAt, zone)}: {dose.takenAt ? "taken" : "not marked"}
              </li>
            ))}
          </ul>
        </details>
      )}
      <ErrorNote error={stop.error} />
      {!ended && (
        <div>
          <Button busy={stop.isPending} onClick={() => stop.mutate()}>
            Stop reminder
          </Button>
        </div>
      )}
    </li>
  );
}

function AddReminder({ patient, first }: { patient: MedicinePatient; first: string }) {
  const client = useQueryClient();
  const [times, setTimes] = useState(1);
  const add = useMutation({
    mutationFn: (values: FormData) =>
      call<MedicineReminder>(
        api.POST("/api/v1/medicine-reminders", {
          body: {
            patientId: patient.id,
            medicine: text(values, "medicine") ?? "",
            instructions: text(values, "instructions"),
            times: values.getAll("time").map(String).filter(Boolean),
            startDate: text(values, "startDate") ?? first,
            endDate: text(values, "endDate") ?? first,
          },
        }),
      ),
    onSuccess: () => {
      setTimes(1);
      return client.invalidateQueries({ queryKey: ["medicine-reminders", patient.id] });
    },
  });
  const { error } = add;
  return (
    <section aria-labelledby="add-reminder" className="grid max-w-prose gap-3">
      <h2 id="add-reminder">Add a reminder for {patient.fullName}</h2>
      <p className="text-ink-soft">Enter only what was prescribed, as written. The patient sees it in the hospital&apos;s app and marks each dose as taken.</p>
      <Form key={add.data?.id ?? "new"} submit="Add reminder" busy={add.isPending} error={error} onSubmit={add.mutate}>
        <TextField label="Medicine" name="medicine" required maxLength={100} hint="Name and strength, such as Amoxicillin 250 mg" error={error} />
        <TextField label="Instructions" name="instructions" maxLength={300} hint="As given, such as 1 tablet after breakfast" error={error} />
        <fieldset className="grid gap-2">
          <legend className="font-medium">Times of the day</legend>
          <div className="flex flex-wrap gap-2">
            {Array.from({ length: times }, (_, index) => (
              <input key={index} type="time" name="time" required={index === 0} aria-label={`Time ${index + 1}`} className="min-h-10 rounded-2xl border border-rule px-2" />
            ))}
          </div>
          {times < MAX_TIMES && (
            <div>
              <Button onClick={() => setTimes(times + 1)}>Add a time</Button>
            </div>
          )}
        </fieldset>
        <div className="grid gap-4 xs:grid-cols-2">
          <TextField label="From" name="startDate" type="date" required min={first} defaultValue={first} error={error} />
          <TextField label="To" name="endDate" type="date" required min={first} defaultValue={addDays(first, 4)} error={error} />
        </div>
      </Form>
    </section>
  );
}
