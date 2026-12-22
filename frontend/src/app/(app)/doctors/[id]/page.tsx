"use client";

import { useParams } from "next/navigation";
import { useState } from "react";

import { Button, Empty, ErrorNote, Loading, PageHeader } from "@/components/ui";
import { DoctorDialog } from "@/features/doctor-dialog";
import { Exceptions } from "@/features/exceptions";
import { WorkingHoursEditor } from "@/features/working-hours";
import { today, useDepartments, useDoctors, useHospital } from "@/lib/queries";

export default function DoctorPage() {
  const { id } = useParams<{ id: string }>();
  const [editing, setEditing] = useState(false);
  const hospital = useHospital();
  const doctors = useDoctors();
  const departments = useDepartments();
  const doctor = doctors.data?.find((d) => d.id === id);
  const error = hospital.error ?? doctors.error ?? departments.error;

  if (error) {
    return <ErrorNote error={error} />;
  }
  if (!hospital.data || !doctors.data || !departments.data) {
    return <Loading what="the doctor" />;
  }
  if (!doctor) {
    return <Empty>This doctor doesn&rsquo;t exist.</Empty>;
  }
  return (
    <>
      <title>{`${doctor.fullName} | Niva`}</title>
      <PageHeader title={doctor.fullName}>
        <Button onClick={() => setEditing(true)}>Edit profile</Button>
      </PageHeader>
      <p className="mb-8 text-ink-soft">
        {doctor.specialization}, visits of {doctor.consultationMinutes} minutes
        {!doctor.active && ". Inactive, so nobody can book"}
      </p>
      <section className="mb-10">
        <h2 className="mb-3">Weekly hours</h2>
        <WorkingHoursEditor doctorId={doctor.id} />
      </section>
      <section>
        <h2 className="mb-3">Time off and extra hours</h2>
        <Exceptions doctorId={doctor.id} from={today(hospital.data.timeZone)} />
      </section>
      {editing && <DoctorDialog doctor={doctor} departments={departments.data} onClose={() => setEditing(false)} />}
    </>
  );
}
