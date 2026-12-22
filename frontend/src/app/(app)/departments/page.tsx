"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";

import { Button, Cell, Dialog, Empty, ErrorNote, Form, Loading, PageHeader, Row, SelectField, Table, Tag, text, TextField } from "@/components/ui";
import { api, call } from "@/lib/api/client";
import type { Department } from "@/lib/api/types";
import { useDepartments } from "@/lib/queries";

export default function DepartmentsPage() {
  const [editing, setEditing] = useState<Department | "new">();
  const departments = useDepartments();
  return (
    <>
      <title>Departments | Niva</title>
      <PageHeader title="Departments">
        <Button look="primary" onClick={() => setEditing("new")}>
          Add department
        </Button>
      </PageHeader>
      <ErrorNote error={departments.error} retry={() => void departments.refetch()} />
      {departments.isPending && <Loading what="departments" />}
      {departments.data?.length === 0 && <Empty>No departments yet. Add the first one, then its doctors.</Empty>}
      {departments.data && departments.data.length > 0 && (
        <Table label="Departments" columns={["Name", "Description", "Status", "Edit"]}>
          {departments.data.map((department) => (
            <Row key={department.id}>
              <Cell>
                <span className="font-medium">{department.name}</span>
              </Cell>
              <Cell>{department.description}</Cell>
              <Cell>{department.active ? <Tag tone="good">Active</Tag> : <Tag tone="neutral">Inactive</Tag>}</Cell>
              <Cell>
                <Button look="quiet" aria-label={`Edit ${department.name}`} onClick={() => setEditing(department)}>
                  Edit
                </Button>
              </Cell>
            </Row>
          ))}
        </Table>
      )}
      {editing && <DepartmentDialog department={editing === "new" ? undefined : editing} onClose={() => setEditing(undefined)} />}
    </>
  );
}

function DepartmentDialog({ department, onClose }: { department?: Department; onClose: () => void }) {
  const client = useQueryClient();
  const onSuccess = async () => {
    await client.invalidateQueries({ queryKey: ["departments"] });
    onClose();
  };
  const save = useMutation({
    mutationFn: (values: FormData) => {
      const body = { name: text(values, "name") ?? "", description: text(values, "description") };
      return call(
        department
          ? api.PUT("/api/v1/departments/{id}", { params: { path: { id: department.id } }, body: { ...body, active: values.get("active") === "true" } })
          : api.POST("/api/v1/departments", { body }),
      );
    },
    onSuccess,
  });
  return (
    <Dialog title={department ? `Edit ${department.name}` : "Add department"} onClose={onClose}>
      <Form submit={department ? "Save changes" : "Add department"} busy={save.isPending} error={save.error} onSubmit={save.mutate}>
        <TextField label="Name" name="name" defaultValue={department?.name} required maxLength={100} error={save.error} />
        <TextField label="Description" name="description" defaultValue={department?.description ?? ""} maxLength={500} error={save.error} hint="Helps the AI receptionist suggest the right department" />
        {department && (
          <SelectField label="Status" name="active" defaultValue={String(department.active)} error={save.error}>
            <option value="true">Active</option>
            <option value="false">Inactive</option>
          </SelectField>
        )}
      </Form>
    </Dialog>
  );
}
