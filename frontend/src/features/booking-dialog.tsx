"use client";

import { useMutation } from "@tanstack/react-query";
import { useState } from "react";

import { Button, Dialog, ErrorNote, Form, text, TextField } from "@/components/ui";
import { api, call } from "@/lib/api/client";
import type { Appointment, Doctor, Patient, Slot } from "@/lib/api/types";
import { useRefreshAppointments } from "@/lib/queries";
import { formatMoment } from "@/lib/time";

import { PatientForm } from "./patient-form";
import { usePatientSearch } from "./patient-search";

type Props = { doctor: Doctor; slot: Slot; zone: string; onClose: () => void };

/** Choose or register the patient, then book. */
export function BookingDialog({ doctor, slot, zone, onClose }: Props) {
  const [patient, setPatient] = useState<Patient>();
  const [registering, setRegistering] = useState(false);
  // One key per dialog: pressing the button again after a lost answer can't book twice.
  const [key] = useState(() => crypto.randomUUID());
  const refresh = useRefreshAppointments();
  const book = useMutation({
    mutationFn: (values: FormData) =>
      call<Appointment>(
        api.POST("/api/v1/appointments", {
          params: { header: { "Idempotency-Key": key } },
          body: { patientId: patient?.id ?? "", doctorId: doctor.id, startAt: slot.startAt, reason: text(values, "reason") },
        }),
      ),
    onSettled: refresh,
    onSuccess: onClose,
  });

  return (
    <Dialog title={`Book ${doctor.fullName}, ${formatMoment(slot.startAt, zone)}`} onClose={onClose}>
      {patient ? (
        <Form submit="Book appointment" busy={book.isPending} error={book.error} onSubmit={book.mutate}>
          <div className="flex items-center justify-between gap-3 border-y border-rule py-2">
            <p>
              <span className="font-medium">{patient.fullName}</span> <span className="text-ink-soft">{patient.phone}</span>
            </p>
            <Button look="quiet" onClick={() => setPatient(undefined)}>
              Change patient
            </Button>
          </div>
          <TextField label="Reason for the visit" name="reason" maxLength={200} error={book.error} hint="Optional and short" />
        </Form>
      ) : registering ? (
        <>
          <Button look="quiet" className="mb-3" onClick={() => setRegistering(false)}>
            Back to search
          </Button>
          <PatientForm onSaved={setPatient} />
        </>
      ) : (
        <PatientPicker onPick={setPatient} onRegister={() => setRegistering(true)} />
      )}
    </Dialog>
  );
}

function PatientPicker({ onPick, onRegister }: { onPick: (patient: Patient) => void; onRegister: () => void }) {
  const [query, setQuery] = useState("");
  const found = usePatientSearch(query, 0, 6);
  return (
    <div className="grid gap-4">
      <TextField label="Find the patient" name="patient" type="search" autoComplete="off" autoFocus value={query} onChange={(e) => setQuery(e.target.value)} hint="Name or phone number" />
      <ErrorNote error={found.error} />
      <ul aria-label="Patients found" aria-live="polite" className="divide-y divide-rule border-y border-rule">
        {found.data?.items.map((patient) => (
          <li key={patient.id}>
            <button type="button" onClick={() => onPick(patient)} className="flex min-h-11 w-full items-center justify-between gap-3 px-2 text-left hover:bg-gentian-tint">
              <span className="font-medium">{patient.fullName}</span>
              <span className="text-ink-soft">{patient.phone}</span>
            </button>
          </li>
        ))}
        {found.data?.items.length === 0 && <li className="px-2 py-3 text-ink-soft">Nobody found. Register them as a new patient.</li>}
      </ul>
      <div>
        <Button onClick={onRegister}>Register new patient</Button>
      </div>
    </div>
  );
}
