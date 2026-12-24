"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import Link from "next/link";
import { useState } from "react";

import { LANGUAGES } from "@/components/languages";
import { Button, SelectField, TextField } from "@/components/ui";
import { BLOOD_GROUPS, BLOOD_TEXTS, type BloodGroup, type BloodTexts } from "@/features/blood-texts";
import { CARE_TEXTS } from "@/features/care-texts";
import { TEXTS } from "@/features/patient-chat-texts";
import { call, patientApi, publicApi } from "@/lib/api/client";
import { ApiError } from "@/lib/api/errors";
import type { BloodBank, BloodSearch, Language, MyDonor } from "@/lib/api/types";

/** The directory of the health ministry, for blood banks beyond the hospital's list. */
const OFFICIAL_DIRECTORY = "https://eraktkosh.mohfw.gov.in/";

type Api = ReturnType<typeof patientApi>;

/**
 * Blood banks of the hospital's list, which anyone may see, and, with a verified number, volunteer donors: only
 * the first names until a caller asks for a number that the donor agreed to share.
 */
export function BloodHelp({ slug, language, token }: { slug: string; language: Language; token?: string }) {
  const texts = CARE_TEXTS[language].blood;
  const blood = BLOOD_TEXTS[language];
  return (
    <div className="grid gap-6">
      <p className="border-l-4 border-iodine bg-iodine-tint px-4 py-3">
        {texts.urgent}{" "}
        <a href="tel:112" className="font-semibold text-iodine underline underline-offset-4">
          {TEXTS[language].call112}
        </a>
      </p>
      <Banks slug={slug} language={language} />
      <section aria-labelledby="donors" className="grid gap-3">
        <h2 id="donors" className="text-lg">
          {blood.donors}
        </h2>
        {token ? (
          <Donors key={token} token={token} language={language} />
        ) : (
          <p>
            {blood.signIn}{" "}
            <Link href={`/care/${slug}/my-care`} className="font-medium text-gentian underline underline-offset-4">
              {CARE_TEXTS[language].services["my-care"].name}
            </Link>
          </p>
        )}
      </section>
      <p>{texts.explain}</p>
      <a href={OFFICIAL_DIRECTORY} target="_blank" rel="noreferrer" className="flex min-h-12 items-center justify-self-start rounded-sm border border-gentian px-4 font-medium text-gentian hover:bg-gentian-tint">
        {texts.open}
      </a>
      <p>{texts.confirm}</p>
    </div>
  );
}

function Banks({ slug, language }: { slug: string; language: Language }) {
  const texts = BLOOD_TEXTS[language];
  const banks = useQuery({
    queryKey: ["blood-banks", slug],
    queryFn: () => call<BloodBank[]>(publicApi.GET("/api/v1/public/hospitals/{slug}/blood-banks", { params: { path: { slug } } })),
  });
  return (
    <section aria-labelledby="banks" className="grid gap-3">
      <h2 id="banks" className="text-lg">
        {texts.banks}
      </h2>
      {banks.isError && <p role="alert">{texts.failed}</p>}
      {banks.data?.length === 0 && <p className="text-ink-soft">{texts.noBanks}</p>}
      <ul className="grid gap-3">
        {banks.data?.map((bank) => (
          <li key={bank.id} aria-label={bank.name} className="grid gap-1 rounded-md border border-rule p-3">
            <p className="font-medium">{bank.name}</p>
            <p>
              {bank.address}, {bank.district}
              {bank.openAllDay && ` · ${texts.allDay}`}
            </p>
            {bank.phone && (
              <a href={`tel:${bank.phone.replace(/[^\d+]/g, "")}`} className="flex min-h-10 items-center justify-self-start font-medium text-gentian underline underline-offset-4">
                {texts.call} {bank.phone}
              </a>
            )}
            <p className="text-sm text-ink-soft">{texts.verified(bank.source, formatDay(bank.verifiedOn, language))}</p>
          </li>
        ))}
      </ul>
    </section>
  );
}

function Donors({ token, language }: { token: string; language: Language }) {
  const [api] = useState<Api>(() => patientApi(token));
  return (
    <>
      <FindDonors api={api} language={language} />
      <BecomeDonor api={api} token={token} language={language} />
    </>
  );
}

function FindDonors({ api, language }: { api: Api; language: Language }) {
  const texts = BLOOD_TEXTS[language];
  const search = useMutation({
    mutationFn: (values: FormData) =>
      call<BloodSearch>(
        api.GET("/api/v1/my-care/blood", {
          params: { query: { bloodGroup: values.get("bloodGroup") as BloodGroup, district: String(values.get("district") ?? "").trim() || undefined } },
        }),
      ),
  });
  const found = search.data;
  return (
    <div className="grid gap-3">
      <form
        className="grid gap-3"
        onSubmit={(event) => {
          event.preventDefault();
          search.mutate(new FormData(event.currentTarget));
        }}
      >
        <GroupField label={texts.group} name="bloodGroup" />
        <TextField label={texts.district} name="district" maxLength={100} autoComplete="address-level2" />
        <Button type="submit" look="primary" busy={search.isPending} className="min-h-12 justify-self-start">
          {texts.search}
        </Button>
      </form>
      {search.isError && <p role="alert">{texts.failed}</p>}
      {found && (
        <div className="grid gap-2" role="status">
          {found.donors.length === 0 ? <p>{texts.noDonors}</p> : <p className="text-ink-soft">{texts.respect}</p>}
          <ul aria-label={texts.donors} className="grid gap-2">
            {found.donors.map((donor) => (
              <DonorItem key={donor.id} api={api} donor={donor} texts={texts} />
            ))}
          </ul>
          {found.otherDonors > 0 && <p>{texts.others(found.otherDonors)}</p>}
        </div>
      )}
    </div>
  );
}

function DonorItem({ api, donor, texts }: { api: Api; donor: BloodSearch["donors"][number]; texts: BloodTexts }) {
  const contact = useMutation({
    mutationFn: () => call<{ phone: string }>(api.POST("/api/v1/my-care/blood/donors/{id}/contact", { params: { path: { id: donor.id } } })),
  });
  return (
    <li aria-label={donor.firstName} className="flex flex-wrap items-center gap-3 rounded-md border border-rule p-3">
      <span className="font-medium">{donor.firstName}</span>
      <span className="text-ink-soft">{donor.district}</span>
      {contact.data ? (
        <a href={`tel:${contact.data.phone}`} className="flex min-h-10 items-center font-medium text-gentian underline underline-offset-4">
          {texts.call} {contact.data.phone}
        </a>
      ) : (
        <Button busy={contact.isPending} onClick={() => contact.mutate()}>
          {texts.getNumber}
        </Button>
      )}
      {contact.isError && (
        <span role="alert" className="text-iodine">
          {contact.error instanceof ApiError && contact.error.status === 429 ? texts.limit : texts.failed}
        </span>
      )}
    </li>
  );
}

function BecomeDonor({ api, token, language }: { api: Api; token: string; language: Language }) {
  const texts = BLOOD_TEXTS[language];
  const client = useQueryClient();
  const key = ["my-donor", token];
  const mine = useQuery({ queryKey: key, queryFn: () => call<MyDonor>(api.GET("/api/v1/my-care/blood/donor")) });
  const save = useMutation({
    mutationFn: (values: FormData) =>
      call<MyDonor>(
        api.PUT("/api/v1/my-care/blood/donor", {
          body: {
            fullName: String(values.get("fullName") ?? ""),
            bloodGroup: values.get("bloodGroup") as BloodGroup,
            district: String(values.get("district") ?? ""),
            sharePhone: values.get("sharePhone") === "on",
            consent: values.get("consent") === "on",
          },
        }),
      ),
    onSuccess: (data) => client.setQueryData(key, data),
  });
  const withdraw = useMutation({
    mutationFn: () => call<void>(api.POST("/api/v1/my-care/blood/donor/withdraw")),
    onSuccess: () => client.invalidateQueries({ queryKey: key }),
  });
  const donor = mine.data;
  if (!donor) {
    return null;
  }
  return (
    <section aria-labelledby="become-donor" className="grid gap-3 border-t border-rule pt-4">
      <h3 id="become-donor">{texts.become}</h3>
      {donor.registered && <p role="status">{texts.registered}</p>}
      <form
        key={String(donor.registered)}
        className="grid gap-3"
        onSubmit={(event) => {
          event.preventDefault();
          save.mutate(new FormData(event.currentTarget));
        }}
      >
        <TextField label={texts.name} name="fullName" required maxLength={100} autoComplete="name" defaultValue={donor.fullName ?? ""} />
        <GroupField label={texts.yourGroup} name="bloodGroup" defaultValue={donor.bloodGroup ?? ""} />
        <TextField label={texts.yourDistrict} name="district" required maxLength={100} autoComplete="address-level2" defaultValue={donor.district ?? ""} />
        <label className="flex min-h-12 items-start gap-3">
          <input type="checkbox" name="sharePhone" defaultChecked={donor.sharePhone} className="mt-1 size-5 shrink-0 accent-gentian" />
          <span>
            <span className="font-medium">{texts.share}</span>
            <span className="block text-sm text-ink-soft">{texts.shareHint}</span>
          </span>
        </label>
        <label className="flex min-h-12 items-center gap-3 font-medium">
          <input type="checkbox" name="consent" required className="size-5 shrink-0 accent-gentian" />
          {texts.consent}
        </label>
        {save.isError && <p role="alert">{texts.failed}</p>}
        <div className="flex flex-wrap gap-3">
          <Button type="submit" look="primary" busy={save.isPending} className="min-h-12">
            {donor.registered ? texts.save : texts.register}
          </Button>
          {donor.registered && (
            <Button busy={withdraw.isPending} className="min-h-12" onClick={() => withdraw.mutate()}>
              {texts.withdraw}
            </Button>
          )}
        </div>
      </form>
    </section>
  );
}

function GroupField({ label, name, defaultValue = "" }: { label: string; name: string; defaultValue?: string }) {
  return (
    <SelectField label={label} name={name} required defaultValue={defaultValue}>
      <option value="" disabled />
      {Object.entries(BLOOD_GROUPS).map(([value, shown]) => (
        <option key={value} value={value}>
          {shown}
        </option>
      ))}
    </SelectField>
  );
}

function formatDay(day: string, language: Language): string {
  return new Intl.DateTimeFormat(`${LANGUAGES[language].tag}-IN`, { timeZone: "UTC", day: "numeric", month: "long", year: "numeric" }).format(new Date(`${day}T00:00:00Z`));
}
