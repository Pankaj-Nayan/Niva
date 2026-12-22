"use client";

import Link from "next/link";
import { useState } from "react";

import { Pager } from "@/components/pager";
import { Button, Cell, Dialog, Empty, ErrorNote, Loading, PageHeader, Row, Table, TextField } from "@/components/ui";
import { PatientForm } from "@/features/patient-form";
import { usePatientSearch } from "@/features/patient-search";
import type { Patient } from "@/lib/api/types";
import { useSession } from "@/lib/auth/use-session";

export default function PatientsPage() {
  const [query, setQuery] = useState("");
  const [page, setPage] = useState(0);
  const [editing, setEditing] = useState<Patient | "new">();
  const admin = useSession().user?.role === "HOSPITAL_ADMIN";
  const patients = usePatientSearch(query, page, 20);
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
      {patients.isPending && <Loading what="patients" />}
      {patients.data?.items.length === 0 && <Empty>{query ? "Nobody matches. Check the spelling, or register a new patient." : "No patients yet. Register the first one."}</Empty>}
      {patients.data && patients.data.items.length > 0 && (
        <>
          <Table label="Patients" columns={["Name", "Phone", "Email", "Date of birth", "Edit"]}>
            {patients.data.items.map((patient) => (
              <Row key={patient.id}>
                <Cell>
                  <span className="font-medium">{patient.fullName}</span>
                </Cell>
                <Cell>{patient.phone}</Cell>
                <Cell label="Email">{patient.email ?? "Not given"}</Cell>
                <Cell label="Date of birth">{patient.dateOfBirth ?? "Not given"}</Cell>
                <Cell>
                  <Button look="quiet" aria-label={`Edit ${patient.fullName}`} onClick={() => setEditing(patient)}>
                    Edit
                  </Button>
                  {admin && (
                    <Link href={`/access-log?patient=${patient.id}`} aria-label={`Access log of ${patient.fullName}`} className="ml-3 font-medium text-gentian underline">
                      Access log
                    </Link>
                  )}
                </Cell>
              </Row>
            ))}
          </Table>
          <Pager page={page} pages={patients.data.totalPages} onChange={setPage} />
        </>
      )}
      {editing && (
        <Dialog title={editing === "new" ? "Register patient" : `Edit ${editing.fullName}`} onClose={() => setEditing(undefined)}>
          <PatientForm patient={editing === "new" ? undefined : editing} onSaved={() => setEditing(undefined)} />
        </Dialog>
      )}
    </>
  );
}
