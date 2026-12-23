"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { LANGUAGE_OPTIONS } from "@/components/languages";
import { Dialog, ErrorNote, Form, Loading, SelectField, text, TextField } from "@/components/ui";
import { api, call } from "@/lib/api/client";
import type { Patient, Relationship } from "@/lib/api/types";

export const RELATIONSHIPS: Record<Relationship, string> = {
  SPOUSE: "Spouse",
  CHILD: "Child",
  PARENT: "Parent",
  SIBLING: "Brother or sister",
  GRANDPARENT: "Grandparent",
  GRANDCHILD: "Grandchild",
  OTHER: "Other relative",
};

/** Who a patient is reached through: the holder of the number first, then the family members it reaches. */
export function FamilyDialog({ patient, onClose }: { patient: Patient; onClose: () => void }) {
  const client = useQueryClient();
  const family = useQuery({
    queryKey: ["patients", patient.id, "family"],
    queryFn: () => call<Patient[]>(api.GET("/api/v1/patients/{id}/family", { params: { path: { id: patient.id } } })),
  });
  const members = family.data ?? [];
  const holder = members[0];
  const add = useMutation({
    mutationFn: (values: FormData) =>
      call<Patient>(
        api.POST("/api/v1/patients/{id}/family", {
          params: { path: { id: holder?.id ?? patient.id } },
          body: {
            fullName: text(values, "fullName") ?? "",
            relationship: values.get("relationship") as Relationship,
            dateOfBirth: text(values, "dateOfBirth"),
            gender: text(values, "gender") as Patient["gender"] & string,
            language: text(values, "language") as Patient["language"] & string,
            consent: values.get("consent") === "on",
          },
        }),
      ),
    onSuccess: () => client.invalidateQueries({ queryKey: ["patients"] }),
  });
  const { error } = add;
  return (
    <Dialog title={`Family of ${patient.fullName}`} onClose={onClose}>
      <ErrorNote error={family.error} retry={() => void family.refetch()} />
      {family.isPending && <Loading what="the family" />}
      {holder && (
        <>
          <p>
            Reached through <span className="font-medium">{holder.phone}</span>, the number of {holder.fullName}.
          </p>
          <ul aria-label="Family members" className="grid gap-1">
            {members.slice(1).map((member) => (
              <li key={member.id}>
                <span className="font-medium">{member.fullName}</span> <span className="text-ink-soft">({member.relationship ? RELATIONSHIPS[member.relationship] : "Relative"})</span>
              </li>
            ))}
          </ul>
          {members.length === 1 && <p className="text-ink-soft">No family members yet.</p>}
          <h3 className="mt-4">Add a family member of {holder.fullName}</h3>
          <Form key={members.length} submit="Add family member" busy={add.isPending} error={error} onSubmit={add.mutate}>
            <TextField label="Full name" name="fullName" required maxLength={100} error={error} />
            <SelectField label={`Relation to ${holder.fullName}`} name="relationship" required defaultValue="" error={error}>
              <option value="" disabled />
              {Object.entries(RELATIONSHIPS).map(([value, label]) => (
                <option key={value} value={value}>
                  {label}
                </option>
              ))}
            </SelectField>
            <div className="grid gap-4 xs:grid-cols-2">
              <TextField label="Date of birth" name="dateOfBirth" type="date" error={error} />
              <SelectField label="Gender" name="gender" defaultValue="" error={error}>
                <option value="">Not given</option>
                <option value="FEMALE">Female</option>
                <option value="MALE">Male</option>
                <option value="OTHER">Other</option>
              </SelectField>
            </div>
            <SelectField label="Language of messages" name="language" defaultValue="" error={error}>
              <option value="">The hospital&apos;s usual language</option>
              {LANGUAGE_OPTIONS}
            </SelectField>
            <label className="flex min-h-10 items-center gap-3 font-medium">
              <input type="checkbox" name="consent" required className="size-5 shrink-0 accent-gentian" />
              {holder.fullName} agrees that the hospital reaches this family member through their number.
            </label>
          </Form>
        </>
      )}
    </Dialog>
  );
}
