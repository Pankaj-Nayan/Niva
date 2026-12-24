"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";

import { MaskedPhone } from "@/components/reveal";
import { Button, Cell, Empty, ErrorNote, Form, Loading, Row, SelectField, Table, Tag, text, TextField } from "@/components/ui";
import { BLOOD_GROUPS, type BloodGroup } from "@/features/blood-texts";
import { api, call } from "@/lib/api/client";
import type { BloodBank, BloodDonor } from "@/lib/api/types";
import { formatDay } from "@/lib/time";

const COLUMNS = ["name", "address", "district", "phone", "open_all_day", "verified_on"] as const;

type BankRow = { name: string; address: string; district: string; phone?: string; openAllDay: boolean; verifiedOn: string };

/** Volunteer donors, registered with their consent. Numbers are masked; staff show one, with a reason, to call. */
export function BloodDonors() {
  const [group, setGroup] = useState<BloodGroup | "">("");
  const donors = useQuery({
    queryKey: ["blood-donors", group],
    queryFn: () => call<BloodDonor[]>(api.GET("/api/v1/blood/donors", { params: { query: { bloodGroup: group || undefined } } })),
  });
  return (
    <section aria-labelledby="donors" className="grid gap-4">
      <h2 id="donors">Volunteer donors</h2>
      <div className="max-w-xs">
        <SelectField label="Blood group" name="donorGroup" value={group} onChange={(event) => setGroup(event.target.value as BloodGroup | "")}>
          <option value="">All groups</option>
          {Object.entries(BLOOD_GROUPS).map(([value, shown]) => (
            <option key={value} value={value}>
              {shown}
            </option>
          ))}
        </SelectField>
      </div>
      <ErrorNote error={donors.error} retry={() => void donors.refetch()} />
      {donors.isPending && <Loading what="the donors" />}
      {donors.data?.length === 0 && <Empty>No donors yet.</Empty>}
      {donors.data && donors.data.length > 0 && (
        <Table label="Volunteer donors" columns={["Name", "Group", "District", "Phone", "Callers may get the number", ""]}>
          {donors.data.map((donor) => (
            <DonorRow key={donor.id} donor={donor} />
          ))}
        </Table>
      )}
      <RegisterDonor />
    </section>
  );
}

function DonorRow({ donor }: { donor: BloodDonor }) {
  const client = useQueryClient();
  const withdraw = useMutation({
    mutationFn: () => call<BloodDonor>(api.POST("/api/v1/blood/donors/{id}/withdraw", { params: { path: { id: donor.id } } })),
    onSuccess: () => client.invalidateQueries({ queryKey: ["blood-donors"] }),
  });
  return (
    <Row>
      <Cell label="Name">
        {donor.fullName} {!donor.active && <Tag tone="neutral">Withdrawn</Tag>}
        {donor.self && <span className="block text-sm text-ink-soft">Registered themselves</span>}
      </Cell>
      <Cell label="Group">{BLOOD_GROUPS[donor.bloodGroup]}</Cell>
      <Cell label="District">{donor.district}</Cell>
      <Cell label="Phone">
        <MaskedPhone
          masked={donor.phone}
          label={`Show the number of ${donor.fullName}`}
          reveal={async (reason) =>
            (await call<{ phone: string }>(api.POST("/api/v1/blood/donors/{id}/reveal", { params: { path: { id: donor.id } }, body: { reason } }))).phone
          }
        />
      </Cell>
      <Cell label="Callers may get the number">{donor.sharePhone ? `Yes, given ${donor.timesShared} times` : "No, the hospital calls"}</Cell>
      <Cell>
        {donor.active && (
          <Button look="quiet" busy={withdraw.isPending} onClick={() => withdraw.mutate()}>
            Withdraw
          </Button>
        )}
        <ErrorNote error={withdraw.error} />
      </Cell>
    </Row>
  );
}

function RegisterDonor() {
  const client = useQueryClient();
  const register = useMutation({
    mutationFn: (values: FormData) =>
      call<BloodDonor>(
        api.POST("/api/v1/blood/donors", {
          body: {
            fullName: text(values, "fullName") ?? "",
            phone: text(values, "phone") ?? "",
            bloodGroup: values.get("bloodGroup") as BloodGroup,
            district: text(values, "district") ?? "",
            sharePhone: values.get("sharePhone") === "on",
            consent: values.get("consent") === "on",
          },
        }),
      ),
    onSuccess: () => client.invalidateQueries({ queryKey: ["blood-donors"] }),
  });
  const { error } = register;
  return (
    <div className="grid max-w-prose gap-3">
      <h3>Register a donor</h3>
      <Form key={register.data?.id ?? "new"} submit="Register donor" busy={register.isPending} error={error} onSubmit={register.mutate}>
        <TextField label="Full name" name="fullName" required maxLength={100} error={error} />
        <TextField label="Phone number" name="phone" type="tel" required maxLength={30} error={error} />
        <div className="grid gap-4 xs:grid-cols-2">
          <SelectField label="Blood group" name="bloodGroup" required defaultValue="" error={error}>
            <option value="" disabled />
            {Object.entries(BLOOD_GROUPS).map(([value, shown]) => (
              <option key={value} value={value}>
                {shown}
              </option>
            ))}
          </SelectField>
          <TextField label="District" name="district" required maxLength={100} error={error} />
        </div>
        <label className="flex min-h-10 items-center gap-3">
          <input type="checkbox" name="sharePhone" className="size-5 shrink-0 accent-gentian" />
          The donor agrees that callers with a verified number may get their number
        </label>
        <label className="flex min-h-10 items-center gap-3 font-medium">
          <input type="checkbox" name="consent" required className="size-5 shrink-0 accent-gentian" />
          The donor agrees to be asked for blood, and knows they can stop at any time.
        </label>
      </Form>
    </div>
  );
}

/** The list of blood banks patients see, imported from a verified source file. */
export function BloodBanks({ admin }: { admin: boolean }) {
  const banks = useQuery({ queryKey: ["blood-banks"], queryFn: () => call<BloodBank[]>(api.GET("/api/v1/blood/banks")) });
  return (
    <section aria-labelledby="banks" className="grid gap-4">
      <h2 id="banks">Blood banks</h2>
      <ErrorNote error={banks.error} retry={() => void banks.refetch()} />
      {banks.isPending && <Loading what="the blood banks" />}
      {banks.data?.length === 0 && <Empty>No blood banks yet. {admin ? "Import the list below." : "An admin imports the list."}</Empty>}
      {banks.data && banks.data.length > 0 && (
        <>
          <p className="text-ink-soft">
            From {banks.data[0]?.source}. Patients see when each entry was last checked.
          </p>
          <Table label="Blood banks" columns={["Name", "District", "Phone", "Checked on"]}>
            {banks.data.map((bank) => (
              <Row key={bank.id}>
                <Cell label="Name">
                  {bank.name}
                  <span className="block text-sm text-ink-soft">{bank.address}</span>
                </Cell>
                <Cell label="District">{bank.district}</Cell>
                <Cell label="Phone">{bank.phone ?? "Not given"}</Cell>
                <Cell label="Checked on">{formatDay(bank.verifiedOn, "short")}</Cell>
              </Row>
            ))}
          </Table>
        </>
      )}
      {admin && <ImportBanks />}
    </section>
  );
}

function ImportBanks() {
  const client = useQueryClient();
  const [rows, setRows] = useState<BankRow[] | null>(null);
  const [problem, setProblem] = useState<string | null>(null);
  const upload = useMutation({
    mutationFn: (values: FormData) =>
      call<BloodBank[]>(api.PUT("/api/v1/blood/banks", { body: { source: text(values, "source") ?? "", banks: rows ?? [] } })),
    onSuccess: (data) => {
      client.setQueryData(["blood-banks"], data);
      setRows(null);
    },
  });
  async function read(file: File | undefined) {
    setRows(null);
    setProblem(null);
    if (!file) return;
    try {
      setRows(parseBanks(await file.text()));
    } catch (error) {
      setProblem(error instanceof Error ? error.message : "The file can't be read.");
    }
  }
  return (
    <div className="grid max-w-prose gap-3">
      <h3>Import blood banks</h3>
      <p className="text-ink-soft">
        A CSV file from a verified source, such as the state&apos;s blood bank directory, with the columns {COLUMNS.join(", ")}. Dates as YYYY-MM-DD, open_all_day as yes or no. It replaces the whole list.
      </p>
      <label className="grid gap-1 font-medium">
        CSV file
        <input type="file" accept=".csv,text/csv" onChange={(event) => void read(event.target.files?.[0])} />
      </label>
      {problem && <p role="alert" className="text-iodine">{problem}</p>}
      {rows && (
        <Form submit={`Import ${rows.length} blood banks`} busy={upload.isPending} error={upload.error} disabled={rows.length === 0} onSubmit={upload.mutate}>
          <TextField label="Source" name="source" required maxLength={200} hint="Where the file comes from, such as State blood bank directory, December 2026" error={upload.error} />
        </Form>
      )}
    </div>
  );
}

/** Rows of a CSV file with a header line; fields may be quoted. */
export function parseBanks(csv: string): BankRow[] {
  const lines = splitCsv(csv.replace(/^\uFEFF/, "")).filter((line) => line.some((field) => field.trim() !== ""));
  const header = (lines.shift() ?? []).map((name) => name.trim().toLowerCase());
  const missing = COLUMNS.filter((column) => column !== "phone" && !header.includes(column));
  if (missing.length > 0) {
    throw new Error(`The file has no column ${missing.join(", ")}.`);
  }
  if (lines.length > 500) {
    throw new Error("At most 500 blood banks.");
  }
  return lines.map((fields, index) => {
    const value = (column: string) => (fields[header.indexOf(column)] ?? "").trim();
    const row: BankRow = { name: value("name"), address: value("address"), district: value("district"), phone: value("phone") || undefined, openAllDay: /^(yes|true|1)$/i.test(value("open_all_day")), verifiedOn: value("verified_on") };
    if (!row.name || !row.address || !row.district || !/^\d{4}-\d{2}-\d{2}$/.test(row.verifiedOn)) {
      throw new Error(`Line ${index + 2} needs a name, address, district and a verified_on date as YYYY-MM-DD.`);
    }
    return row;
  });
}

function splitCsv(csv: string): string[][] {
  const lines: string[][] = [];
  let fields: string[] = [];
  let field = "";
  let quoted = false;
  for (let i = 0; i < csv.length; i++) {
    const char = csv[i];
    if (quoted) {
      if (char === '"' && csv[i + 1] === '"') {
        field += '"';
        i++;
      } else if (char === '"') {
        quoted = false;
      } else {
        field += char;
      }
    } else if (char === '"') {
      quoted = true;
    } else if (char === ",") {
      fields.push(field);
      field = "";
    } else if (char === "\n" || char === "\r") {
      if (char === "\r" && csv[i + 1] === "\n") i++;
      fields.push(field);
      lines.push(fields);
      fields = [];
      field = "";
    } else {
      field += char;
    }
  }
  fields.push(field);
  lines.push(fields);
  return lines;
}
