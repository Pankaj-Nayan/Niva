"use client";

import { useMutation } from "@tanstack/react-query";
import { useState } from "react";

import { Pager } from "@/components/pager";
import { RevealButton } from "@/components/reveal";
import {
  Button,
  Cell,
  Dialog,
  Empty,
  ErrorNote,
  Loading,
  PageHeader,
  Row,
  Table,
  TextField,
} from "@/components/ui";
import { FamilyDialog, RELATIONSHIPS } from "@/features/family";
import { PatientData } from "@/features/patient-data";
import { PatientForm } from "@/features/patient-form";
import { usePatientSearch } from "@/features/patient-search";
import { api, call } from "@/lib/api/client";
import type { Patient, RevealedPatient, RevealReason } from "@/lib/api/types";
import { useSession } from "@/lib/auth/use-session";

export default function PatientsPage() {
  const [query, setQuery] = useState("");
  const [page, setPage] = useState(0);
  const [editing, setEditing] = useState<Patient | "new">();
  const [privacyOf, setPrivacyOf] = useState<Patient>();
  const [familyOf, setFamilyOf] = useState<Patient>();
  const admin = useSession().user?.role === "HOSPITAL_ADMIN";
  const patients = usePatientSearch(query, page, 20);
  // Shown in full until the page is left; each reveal is in the access log.
  const [revealed, setRevealed] = useState<Record<string, RevealedPatient>>({});
  const show = async (patient: Patient, reason: RevealReason) => {
    const details = await call<RevealedPatient>(
      api.POST("/api/v1/patients/{id}/reveal", {
        params: { path: { id: patient.id } },
        body: { reason },
      }),
    );
    setRevealed((old) => ({ ...old, [patient.id]: details }));
    return details;
  };
  const edit = useMutation({
    mutationFn: async (patient: Patient) => ({
      ...patient,
      ...(revealed[patient.id] ??
        (patient.masked ? await show(patient, "UPDATING_DETAILS") : {})),
    }),
    onSuccess: setEditing,
  });
  return (
    <>
      <title>Patients | Niva</title>
      <PageHeader title="Patients">
        <Button look="primary" onClick={() => setEditing("new")}>
          Register patient
        </Button>
      </PageHeader>
      <div className="mb-5 max-w-md">
        <TextField
          label="Search"
          name="query"
          type="search"
          autoComplete="off"
          value={query}
          onChange={(event) => {
            setQuery(event.target.value);
            setPage(0);
          }}
          hint="Part of the name or phone number"
        />
      </div>
      <ErrorNote error={patients.error} retry={() => void patients.refetch()} />
      <ErrorNote error={edit.error} />
      <p className="mb-4 max-w-[65ch] text-sm text-ink-soft">
        Phone numbers and birth dates are hidden. Show them when you need them;
        Niva records who showed what, and why. Editing a patient shows them as
        &ldquo;updating their details&rdquo;.
      </p>
      {patients.isPending && <Loading what="patients" />}
      {patients.data?.items.length === 0 && (
        <Empty>
          {query
            ? "Nobody matches. Check the spelling, or register a new patient."
            : "No patients yet. Register the first one."}
        </Empty>
      )}
      {patients.data && patients.data.items.length > 0 && (
        <>
          <Table
            label="Patients"
            columns={["Name", "Phone", "Email", "Date of birth", "Edit"]}
          >
            {patients.data.items.map((patient) => {
              const full = revealed[patient.id];
              const phone = full ? full.phone : patient.phone;
              const born =
                full?.dateOfBirth ??
                (patient.birthYear ? `Born ${patient.birthYear}` : null);
              return (
                <Row key={patient.id}>
                  <Cell>
                    <span className="font-medium">{patient.fullName}</span>
                  </Cell>
                  <Cell>
                    {phone ?? (
                      <>
                        {(full ? full.contactPhone : patient.contactPhone) ??
                          "None"}
                        <span className="block text-sm text-ink-soft">
                          {patient.relationship
                            ? RELATIONSHIPS[patient.relationship]
                            : "Family"}{" "}
                          of {patient.guardianName}
                        </span>
                      </>
                    )}
                    {patient.masked &&
                      !full &&
                      (patient.phone ??
                        patient.contactPhone ??
                        patient.birthYear) !== null && (
                        <RevealButton
                          label={`Show the number and birth date of ${patient.fullName}`}
                          onReveal={(reason) => show(patient, reason)}
                        />
                      )}
                  </Cell>
                  <Cell label="Email">{patient.email ?? "Not given"}</Cell>
                  <Cell label="Date of birth">{born ?? "Not given"}</Cell>
                  <Cell>
                    <Button
                      look="quiet"
                      aria-label={`Edit ${patient.fullName}`}
                      busy={edit.isPending && edit.variables?.id === patient.id}
                      onClick={() => edit.mutate(patient)}
                    >
                      Edit
                    </Button>
                    <Button
                      look="quiet"
                      aria-label={`Family of ${patient.fullName}`}
                      onClick={() => setFamilyOf(patient)}
                    >
                      Family
                    </Button>
                    {admin && (
                      <Button
                        look="quiet"
                        aria-label={`Data of ${patient.fullName}`}
                        onClick={() => setPrivacyOf(patient)}
                      >
                        Data
                      </Button>
                    )}
                  </Cell>
                </Row>
              );
            })}
          </Table>
          <Pager
            page={page}
            pages={patients.data.totalPages}
            onChange={setPage}
          />
        </>
      )}
      {familyOf && (
        <FamilyDialog
          patient={familyOf}
          onClose={() => setFamilyOf(undefined)}
        />
      )}
      {privacyOf && (
        <PatientData
          patient={privacyOf}
          onClose={() => setPrivacyOf(undefined)}
        />
      )}
      {editing && (
        <Dialog
          title={
            editing === "new" ? "Register patient" : `Edit ${editing.fullName}`
          }
          onClose={() => setEditing(undefined)}
        >
          <PatientForm
            patient={editing === "new" ? undefined : editing}
            onSaved={() => setEditing(undefined)}
          />
        </Dialog>
      )}
    </>
  );
}
