"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { Dialog, Form, SelectField, text, TextField } from "@/components/ui";
import { api, call } from "@/lib/api/client";
import type { Department, Doctor, Staff } from "@/lib/api/types";

type Props = { doctor?: Doctor; departments: Department[]; onClose: () => void };

export function DoctorDialog({ doctor, departments, onClose }: Props) {
  const client = useQueryClient();
  const staff = useQuery({ queryKey: ["staff"], queryFn: () => call<Staff[]>(api.GET("/api/v1/staff")) });
  const save = useMutation({
    mutationFn: (values: FormData) => {
      const body = {
        departmentId: text(values, "departmentId") ?? "",
        userId: text(values, "userId"),
        fullName: text(values, "fullName") ?? "",
        specialization: text(values, "specialization") ?? "",
        consultationMinutes: Number(values.get("consultationMinutes")),
      };
      return call(
        doctor
          ? api.PUT("/api/v1/doctors/{id}", { params: { path: { id: doctor.id } }, body: { ...body, active: values.get("active") === "true" } })
          : api.POST("/api/v1/doctors", { body }),
      );
    },
    onSuccess: async () => {
      await client.invalidateQueries({ queryKey: ["doctors"] });
      await client.invalidateQueries({ queryKey: ["slots"] });
      onClose();
    },
  });
  const { error } = save;
  return (
    <Dialog title={doctor ? `Edit ${doctor.fullName}` : "Add doctor"} onClose={onClose}>
      <Form submit={doctor ? "Save changes" : "Add doctor"} busy={save.isPending} disabled={staff.isPending} error={error ?? staff.error} onSubmit={save.mutate}>
        <TextField label="Name" name="fullName" defaultValue={doctor?.fullName} required maxLength={100} error={error} hint="As patients should see it, such as Dr. Meera Rao" />
        <TextField label="Specialization" name="specialization" defaultValue={doctor?.specialization} required maxLength={100} error={error} />
        <SelectField label="Department" name="departmentId" defaultValue={doctor?.departmentId} required error={error}>
          {departments
            .filter((department) => department.active || department.id === doctor?.departmentId)
            .map((department) => (
              <option key={department.id} value={department.id}>
                {department.name}
              </option>
            ))}
        </SelectField>
        <TextField label="Visit length in minutes" name="consultationMinutes" type="number" min={5} max={240} step={5} defaultValue={doctor?.consultationMinutes ?? 15} required error={error} />
        {/* Keyed, so that the saved login is selected once the list has loaded. */}
        <SelectField key={staff.isSuccess ? "loaded" : "loading"} label="Login" name="userId" defaultValue={doctor?.userId ?? ""} error={error} hint="Lets the doctor see their own schedule">
          <option value="">No login</option>
          {staff.data
            ?.filter((member) => member.role === "DOCTOR" && (member.status === "ACTIVE" || member.id === doctor?.userId))
            .map((member) => (
              <option key={member.id} value={member.id}>
                {member.displayName} ({member.email})
              </option>
            ))}
        </SelectField>
        {doctor && (
          <SelectField label="Status" name="active" defaultValue={String(doctor.active)} error={error}>
            <option value="true">Active</option>
            <option value="false">Inactive, can&rsquo;t be booked</option>
          </SelectField>
        )}
      </Form>
    </Dialog>
  );
}
