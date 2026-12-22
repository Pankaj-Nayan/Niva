"use client";

import Link from "next/link";
import { useState } from "react";

import { Button, Cell, Empty, ErrorNote, Loading, PageHeader, Row, Table, Tag } from "@/components/ui";
import { DoctorDialog } from "@/features/doctor-dialog";
import { useDepartments, useDoctors } from "@/lib/queries";

export default function DoctorsPage() {
  const [adding, setAdding] = useState(false);
  const doctors = useDoctors();
  const departments = useDepartments();
  const error = doctors.error ?? departments.error;
  const names = new Map(departments.data?.map((department) => [department.id, department.name]));
  return (
    <>
      <title>Doctors | Niva</title>
      <PageHeader title="Doctors">
        <Button look="primary" disabled={!departments.data?.some((d) => d.active)} onClick={() => setAdding(true)}>
          Add doctor
        </Button>
      </PageHeader>
      <ErrorNote error={error} retry={() => void Promise.all([doctors.refetch(), departments.refetch()])} />
      {!error && doctors.isPending && <Loading what="doctors" />}
      {doctors.data?.length === 0 && (
        <Empty>{departments.data?.length === 0 ? "Add a department first. Doctors always belong to one." : "No doctors yet. Add one here, or invite one under Staff to create the profile and the login together."}</Empty>
      )}
      {doctors.data && doctors.data.length > 0 && (
        <Table label="Doctors" columns={["Name", "Specialization", "Department", "Visit length", "Status"]}>
          {doctors.data.map((doctor) => (
            <Row key={doctor.id}>
              <Cell>
                <Link href={`/doctors/${doctor.id}`} className="font-medium text-gentian underline underline-offset-4">
                  {doctor.fullName}
                </Link>
              </Cell>
              <Cell>{doctor.specialization}</Cell>
              <Cell label="Department">{names.get(doctor.departmentId)}</Cell>
              <Cell label="Visit length">{doctor.consultationMinutes} min</Cell>
              <Cell>{doctor.active ? <Tag tone="good">Active</Tag> : <Tag tone="neutral">Inactive</Tag>}</Cell>
            </Row>
          ))}
        </Table>
      )}
      {adding && <DoctorDialog departments={departments.data ?? []} onClose={() => setAdding(false)} />}
    </>
  );
}
