"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import Link from "next/link";
import { useEffect, useRef, useState } from "react";

import { Button, SelectField, TextField } from "@/components/ui";
import type { BloodRequest } from "@/features/blood-match";
import { BankList, BloodSearchForm, EmergencyNote, LINK, OFFICIAL_DIRECTORY, RequestSummary } from "@/features/blood-search";
import { BLOOD_GROUPS, BLOOD_TEXTS, type BloodGroup, type BloodTexts } from "@/features/blood-texts";
import { CARE_TEXTS } from "@/features/care-texts";
import { call, patientApi, publicApi } from "@/lib/api/client";
import { ApiError } from "@/lib/api/errors";
import type { BloodBank, BloodSearch, Language, MyDonor } from "@/lib/api/types";

type Api = ReturnType<typeof patientApi>;

/**
 * Blood banks of the hospital's list, which anyone may see and sort by how near they are. If none has the blood:
 * volunteer donors, for a verified number, and only the first names until a caller asks for a number that the donor
 * agreed to share.
 */
export function BloodHelp({ slug, language, token }: { slug: string; language: Language; token?: string }) {
  const texts = CARE_TEXTS[language].blood;
  const blood = BLOOD_TEXTS[language];
  const [request, setRequest] = useState<BloodRequest>();
  const results = useRef<HTMLDivElement>(null);
  useEffect(() => {
    // The results are below the form: a screen reader goes on there, and on a phone they come into view
    results.current?.querySelector<HTMLElement>("h2")?.focus();
  }, [request]);
  return (
    <div className="grid gap-6">
      <EmergencyNote language={language} />
      <BloodSearchForm language={language} locate onSearch={setRequest}>
        <a href="#become-donor" className={`${LINK} inline-flex min-h-11 items-center`}>
          {blood.become}
        </a>
      </BloodSearchForm>
      <div ref={results} className="grid gap-6 empty:hidden">
        {request && <RequestSummary request={request} language={language} />}
      </div>
      <Banks slug={slug} language={language} request={request} />
      {request && (
        <section aria-labelledby="donors" className="grid gap-3">
          <h2 id="donors" className="text-xl font-bold text-navy">
            {blood.nobody}
          </h2>
          <p>
            {blood.nobodyHint} {blood.onlyAgreed}
          </p>
          {token ? <FindDonors key={`${token} ${request.group} ${request.area}`} token={token} language={language} request={request} /> : <SignIn slug={slug} language={language} />}
        </section>
      )}
      <section id="become-donor" aria-labelledby="become-donor-title" className="grid scroll-mt-4 gap-3 rounded-card border border-white/90 bg-[#d3f6ff] p-5 shadow-card md:p-6">
        <h2 id="become-donor-title" className="text-xl font-bold text-navy">
          {blood.become}
        </h2>
        {token ? <BecomeDonor key={token} token={token} language={language} /> : <SignIn slug={slug} language={language} />}
      </section>
      <div className="grid gap-2">
        <p>{texts.confirm}</p>
        <p>
          {texts.explain}{" "}
          <a href={OFFICIAL_DIRECTORY} target="_blank" rel="noreferrer" className={LINK}>
            {texts.open}
          </a>
        </p>
      </div>
    </div>
  );
}

function SignIn({ slug, language }: { slug: string; language: Language }) {
  return (
    <p>
      {BLOOD_TEXTS[language].signIn}{" "}
      <Link href={`/care/${slug}/my-care`} className={LINK}>
        {CARE_TEXTS[language].services["my-care"].name}
      </Link>
    </p>
  );
}

function Banks({ slug, language, request }: { slug: string; language: Language; request?: BloodRequest }) {
  const texts = BLOOD_TEXTS[language];
  const banks = useQuery({
    queryKey: ["blood-banks", slug],
    queryFn: () => call<BloodBank[]>(publicApi.GET("/api/v1/public/hospitals/{slug}/blood-banks", { params: { path: { slug } } })),
  });
  return (
    <section aria-labelledby="banks" className="grid gap-3">
      <h2 id="banks" className="text-xl font-bold text-navy">
        {request ? texts.nearest : texts.banks}
      </h2>
      {banks.isError && <p role="alert">{texts.failed}</p>}
      {banks.data?.length === 0 && <p className="text-ink-soft">{texts.noBanks}</p>}
      {banks.data && banks.data.length > 0 && <BankList banks={banks.data} request={request} language={language} />}
    </section>
  );
}

/** Donors of the group in the typed area, or, when there are none, in the other areas of the hospital's list. */
function FindDonors({ token, language, request }: { token: string; language: Language; request: BloodRequest }) {
  const texts = BLOOD_TEXTS[language];
  const [api] = useState<Api>(() => patientApi(token));
  const search = useMutation({
    mutationFn: async () => {
      const find = (district?: string) => call<BloodSearch>(api.GET("/api/v1/my-care/blood", { params: { query: { bloodGroup: request.group, district } } }));
      const nobody = (found: BloodSearch) => found.donors.length === 0 && found.otherDonors === 0;
      const near = request.area ? await find(request.area) : undefined;
      if (near && !nobody(near)) {
        return { ...near, elsewhere: false };
      }
      const all = await find();
      return { ...all, elsewhere: near !== undefined && !nobody(all) };
    },
  });
  const found = search.data;
  return (
    <div className="grid gap-3">
      <Button look="primary" busy={search.isPending} className="min-h-12 justify-self-start" onClick={() => search.mutate()}>
        {texts.search}
      </Button>
      {search.isError && <p role="alert">{texts.failed}</p>}
      {found && (
        <div className="grid gap-2" role="status">
          {found.elsewhere && <p>{texts.otherAreas}</p>}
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
    <li aria-label={donor.firstName} className="flex flex-wrap items-center gap-3 rounded-2xl border border-white/90 bg-[#d3f6ff] p-3 shadow-card">
      <span className="font-medium">{donor.firstName}</span>
      <span className="text-ink-soft">{donor.district}</span>
      {contact.data ? (
        <a href={`tel:${contact.data.phone}`} className="flex min-h-10 items-center font-medium text-accent underline underline-offset-4">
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

function BecomeDonor({ token, language }: { token: string; language: Language }) {
  const texts = BLOOD_TEXTS[language];
  const [api] = useState<Api>(() => patientApi(token));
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
    <>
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
          <input type="checkbox" name="sharePhone" defaultChecked={donor.sharePhone} className="mt-1 size-5 shrink-0 accent-accent" />
          <span>
            <span className="font-medium">{texts.share}</span>
            <span className="block text-sm text-ink-soft">{texts.shareHint}</span>
          </span>
        </label>
        <label className="flex min-h-12 items-center gap-3 font-medium">
          <input type="checkbox" name="consent" required className="size-5 shrink-0 accent-accent" />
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
    </>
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
