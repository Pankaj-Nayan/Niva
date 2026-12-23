"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";

import { LANGUAGE_OPTIONS } from "@/components/languages";
import { Form, SelectField, text, TextField } from "@/components/ui";
import { api, call } from "@/lib/api/client";
import type { Patient, PatientInput } from "@/lib/api/types";

/** Registers a patient, or changes the given one. */
export function PatientForm({ patient, onSaved }: { patient?: Patient; onSaved: (patient: Patient) => void }) {
  const client = useQueryClient();
  const save = useMutation({
    mutationFn: (values: FormData) => {
      const body: PatientInput = {
        fullName: text(values, "fullName") ?? "",
        phone: text(values, "phone"),
        email: text(values, "email"),
        dateOfBirth: text(values, "dateOfBirth"),
        gender: text(values, "gender") as PatientInput["gender"],
        notes: text(values, "notes"),
        language: text(values, "language") as PatientInput["language"],
      };
      return call<Patient>(
        patient
          ? api.PUT("/api/v1/patients/{id}", { params: { path: { id: patient.id } }, body })
          : api.POST("/api/v1/patients", { body }),
      );
    },
    onSuccess: async (saved) => {
      await client.invalidateQueries({ queryKey: ["patients"] });
      onSaved(saved);
    },
  });
  const { error } = save;
  return (
    <Form submit={patient ? "Save changes" : "Register patient"} busy={save.isPending} error={error} onSubmit={save.mutate}>
      <TextField label="Full name" name="fullName" defaultValue={patient?.fullName} required maxLength={100} error={error} />
      {patient?.guardianName ? (
        <TextField
          label="Own phone"
          name="phone"
          type="tel"
          maxLength={30}
          error={error}
          hint={`Leave empty to keep reaching them through the number of ${patient.guardianName}. With a number of their own, they leave the family.`}
        />
      ) : (
        <TextField label="Phone" name="phone" type="tel" defaultValue={patient?.phone ?? ""} required maxLength={30} error={error} />
      )}
      <TextField label="Email" name="email" type="email" defaultValue={patient?.email ?? ""} error={error} hint="Optional. Confirmations and reminders go here." />
      <div className="grid gap-4 xs:grid-cols-2">
        <TextField label="Date of birth" name="dateOfBirth" type="date" defaultValue={patient?.dateOfBirth ?? ""} error={error} />
        <SelectField label="Gender" name="gender" defaultValue={patient?.gender ?? ""} error={error}>
          <option value="">Not given</option>
          <option value="FEMALE">Female</option>
          <option value="MALE">Male</option>
          <option value="OTHER">Other</option>
        </SelectField>
      </div>
      <SelectField label="Language of messages" name="language" defaultValue={patient?.language ?? ""} error={error}>
        <option value="">The hospital&apos;s usual language</option>
        {LANGUAGE_OPTIONS}
      </SelectField>
      <TextField label="Notes" name="notes" defaultValue={patient?.notes ?? ""} maxLength={500} error={error} hint="Administrative only, such as wheelchair access. No medical details." />
    </Form>
  );
}
