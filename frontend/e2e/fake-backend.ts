import type { BrowserContext, Route } from "@playwright/test";

type Role = "PLATFORM_ADMIN" | "HOSPITAL_ADMIN" | "RECEPTIONIST" | "DOCTOR" | "NURSE";
type Appointment = Record<string, unknown> & { id: string; startAt: string; status: string };
type Reminder = {
  id: string; patientId: string; medicine: string; instructions: string | null; times: string[]; startDate: string; endDate: string;
  stopped: boolean; createdByName: string | null; createdAt: string; doses: { dueAt: string; takenAt: string | null }[];
};

type Donor = {
  id: string; fullName: string; phone: string; bloodGroup: string; district: string; sharePhone: boolean; active: boolean; self: boolean;
  consentAt: string; timesShared: number;
};
type Bank = { id: string; name: string; address: string; district: string; phone: string | null; openAllDay: boolean; latitude: number | null; longitude: number | null; source: string; verifiedOn: string };

const ZONE = "Asia/Kolkata";
const HOURS = [9, 10, 11, 12];

/** Just enough of the backend for one hospital, including its refresh token rules. */
export class FakeBackend {
  /** Tokens are numbered: the "cookie" is the number of the last one handed out. */
  private cookie: number | undefined;
  private current = 0;
  private refreshing = false;
  refreshes = 0;
  reuseDetected = false;
  appointments: Appointment[] = [];
  private readonly called = new Set<string>();
  slotTaken = false;
  private agreed = false;
  /** Every request of a page, as "GET /patients". */
  calls: string[] = [];
  accessLog: Record<string, unknown>[] = [];
  /** Phone numbers and birth dates staff asked to see, with why. */
  reveals: { id: string; reason: string }[] = [];
  bookings: Record<string, string>[] = [];
  chat: string[] = [];
  callbacks: Record<string, string | null>[] = [];
  documents: Record<string, string>[] = [];
  language = "ENGLISH";
  /** The backend runs with the demo profile. */
  demo = false;
  /** Conversations handed over to staff. */
  handovers = 0;
  secondStep: "VERIFY" | "SETUP" | undefined;
  verifying: Record<string, string>[] = [];
  patientTokenExpired = false;
  /** Voice calls: whether the backend offers them, how often one was started, and what starting one answers. */
  callsOffered = false;
  callsStarted = 0;
  callAnswer: [number, unknown] = [200, { url: "ws://127.0.0.1:9", token: "call", simulatedSpeech: true, maxSeconds: 900 }];
  /** Whether this phone stays signed in, as its cookie would tell the real backend. */
  remembered = false;
  /** A demo installation: patients to sign in as without a code. Each gets a token of their own. */
  demoPatients: Record<string, string>[] = [];
  demoSignIns: Record<string, string>[] = [];
  demoFails = false;
  confirmations: Record<string, unknown>[] = [];
  resumes: Record<string, unknown>[] = [];
  otherDevices = [{ id: "dev2", name: "Android, Chrome", signedInAt: "2026-11-02T10:00:00Z", lastUsedAt: "2026-12-01T10:00:00Z", current: false }];
  private transcript: Record<string, unknown>[] = [];
  /** Open urgent conversations, as the backend lists them. */
  urgent: (Record<string, unknown> & { id: string })[] = [];
  urgentStreams = 0;
  /** Conversations going on now, and what was said in them; the live page sees changes at its next event. */
  live: (Record<string, unknown> & { id: string })[] = [];
  liveMessages: Record<string, { author: string; content: string }[]> = {};
  liveStreams = 0;
  /** Cases of the care queue, open and resolved. */
  cases: (Record<string, unknown> & { id: string; sessionId: string; state: string })[] = [];
  history: Record<string, Record<string, unknown>[]> = {};
  onDuty: string | null = null;
  readonly patients: ReturnType<typeof patient>[] = [patient("p1", "Asha Verma", "+919876543210")];
  /** Family members reached through the number of the patient app. */
  family: { id: string; fullName: string; relationship: string }[] = [];
  /** Medicine reminders, with today's doses. */
  reminders: Reminder[] = [];
  taken: Record<string, string>[] = [];
  /** Blood banks of the hospital's list, and volunteer donors. */
  banks: Bank[] = [];
  donors: Donor[] = [];
  /** Donor numbers a caller may still get today. */
  contactsLeft = 3;
  /** The hospital's WhatsApp number, as the admin set it, and the patient's choice. */
  whatsApp: { provider: "NONE" | "NOT_LIVE" | "LIVE"; number: string | null; enabled: boolean; checkResult: string | null; checkedAt: string | null } = {
    provider: "NOT_LIVE", number: null, enabled: false, checkResult: null, checkedAt: null,
  };
  whatsAppOptIn = false;
  /** The hospital's Telegram bot; the token is never sent back. */
  telegram: { live: boolean; username: string | null; enabled: boolean; checkResult: string | null; checkedAt: string | null } = {
    live: false, username: null, enabled: false, checkResult: null, checkedAt: null,
  };
  telegramToken: string | null = null;
  /** False: the backend runs without the development simulator, as in production. */
  simulator = true;
  toolCalls: Record<string, unknown>[] = [];
  /** Replies to simulated patients, by messenger. */
  simulated: Record<string, { text: string; asksForContact: boolean; at: string }[]> = { WHATSAPP: [], TELEGRAM: [] };
  private simulatorAgreed = new Set<string>();
  private simulatorShared = false;
  /** Messages to patients, newest first, with masked numbers. */
  outbox: Record<string, unknown>[] = [];

  constructor(readonly role: Role) {}

  async attach(context: BrowserContext, loggedIn = true) {
    if (loggedIn) {
      this.cookie = this.current = 1;
    }
    await context.route("http://localhost:8080/**", (route) => this.handle(route));
  }

  private demoName(): string | undefined {
    const id = this.demoSignIns.at(-1)?.patient;
    return this.demoPatients.find((patient) => patient.id === id)?.name;
  }

  private myCare(call: string, body: Record<string, string>, url: URL): [number, unknown] {
    if (call === "GET /my-care/appointments") {
      const mine = this.appointments.map((a) => ({ id: a.id, doctorId: "d1", doctorName: "Dr. Meera Rao", startAt: a.startAt, status: a.status, token: this.queue().find((t) => t.appointmentId === a.id) ?? null, patientId: a.patientId ?? "p1", patientName: a.patientName ?? "Asha Verma" }));
      const [upcoming, past] = [true, false].map((booked) => mine.filter((a) => (a.status === "BOOKED") === booked));
      return [200, { patientName: this.demoName() ?? (mine.length > 0 || this.family.length > 0 ? "Asha Verma" : null), phone: "+••••••••6789", timeZone: ZONE, upcoming, past, family: this.family }];
    }
    if (call === "POST /my-care/family") {
      if (String(body.consent) !== "true") return [400, { detail: "Consent is needed", errors: { consent: "must be true" } }];
      this.family.push({ id: `f${this.family.length}`, fullName: body.fullName ?? "", relationship: body.relationship ?? "OTHER" });
      return [201, this.family.at(-1)];
    }
    if (call === "GET /my-care/medicines") {
      const names = new Map([["p1", "Asha Verma"], ...this.family.map((f): [string, string] => [f.id, f.fullName])]);
      const current = this.reminders.filter((r) => !r.stopped).map(({ id, patientId, medicine, instructions, endDate, doses }) => ({ id, patientId, patientName: names.get(patientId) ?? null, medicine, instructions, endDate, doses }));
      return [200, { timeZone: ZONE, reminders: current }];
    }
    const marking = /^POST \/my-care\/medicines\/(\w+)\/taken$/.exec(call);
    if (marking) {
      const dose = this.reminders.find((r) => r.id === marking[1])?.doses.find((d) => d.dueAt === body.dueAt);
      if (!dose) return [400, { detail: "There is no such dose" }];
      this.taken.push(body);
      dose.takenAt ??= new Date().toISOString();
      return [204, undefined];
    }
    if (call === "GET /my-care/whatsapp") return [200, { offered: this.whatsApp.enabled, optedIn: this.whatsAppOptIn }];
    if (call === "PUT /my-care/whatsapp") {
      if (!this.whatsApp.enabled) return [409, { detail: "The hospital doesn't send messages on WhatsApp" }];
      this.whatsAppOptIn = String(body.optIn) === "true";
      return [200, { offered: true, optedIn: this.whatsAppOptIn }];
    }
    if (call === "GET /my-care/blood") {
      const group = this.donors.filter((d) => d.active && d.bloodGroup === url.searchParams.get("bloodGroup") && d.phone !== "+919123456789");
      const district = url.searchParams.get("district");
      const near = group.filter((d) => !district || d.district.toLowerCase() === district.toLowerCase());
      const sharing = near.filter((d) => d.sharePhone);
      return [200, { banks: this.banks, donors: sharing.map((d) => ({ id: d.id, firstName: d.fullName.split(" ")[0], district: d.district })), otherDonors: near.length - sharing.length }];
    }
    const contact = /^POST \/my-care\/blood\/donors\/(\w+)\/contact$/.exec(call);
    if (contact) {
      const donor = this.donors.find((d) => d.id === contact[1] && d.active && d.sharePhone);
      if (!donor) return [404, {}];
      if (this.contactsLeft <= 0) return [429, { detail: "Too many donor numbers today" }];
      this.contactsLeft--;
      donor.timesShared++;
      return [200, { phone: donor.phone }];
    }
    const mine = () => this.donors.find((d) => d.phone === "+919123456789" && d.active);
    if (call === "GET /my-care/blood/donor") {
      const me = mine();
      return [200, me ? { registered: true, fullName: me.fullName, bloodGroup: me.bloodGroup, district: me.district, sharePhone: me.sharePhone } : { registered: false, fullName: null, bloodGroup: null, district: null, sharePhone: false }];
    }
    if (call === "PUT /my-care/blood/donor") {
      if (String(body.consent) !== "true") return [400, { detail: "Consent is needed" }];
      const input = body as unknown as { fullName: string; bloodGroup: string; district: string; sharePhone: boolean };
      const me = mine();
      if (me) Object.assign(me, input);
      else this.donors.push({ id: `bd${this.donors.length}`, ...input, phone: "+919123456789", active: true, self: true, consentAt: new Date().toISOString(), timesShared: 0 });
      return [200, { registered: true, ...input }];
    }
    if (call === "POST /my-care/blood/donor/withdraw") {
      const me = mine();
      if (me) me.active = false;
      return [204, undefined];
    }
    if (call === "GET /my-care/messages") {
      const at = new Date().toISOString();
      const messages = [
        { kind: "BOOKED", channel: "SMS", outcome: "SENT", at },
        { kind: "REMINDER", channel: "SMS", outcome: "NOT_SENT", at },
      ];
      return [200, { timeZone: ZONE, appointments: this.appointments.map((a) => ({ id: a.id, doctorName: "Dr. Meera Rao", startAt: a.startAt, status: a.status, messages })) }];
    }
    if (call === "GET /my-care/devices") {
      const current = { id: "dev1", name: "iPhone, Safari", signedInAt: new Date().toISOString(), lastUsedAt: new Date().toISOString(), current: true };
      return [200, [...(this.remembered ? [current] : []), ...this.otherDevices]];
    }
    const removed = /^DELETE \/my-care\/devices\/(\w+)$/.exec(call);
    if (removed) {
      this.otherDevices = this.otherDevices.filter((d) => d.id !== removed[1]);
      return [204, undefined];
    }
    if (call === "GET /my-care/doctors") return [200, [{ id: "d1", name: "Dr. Meera Rao", specialization: null, department: "Heart" }]];
    if (call === "GET /my-care/doctors/d1/slots") return [200, HOURS.map((hour) => ({ startAt: slot(url.searchParams.get("to") ?? "", hour).startAt }))];
    if (call === "POST /my-care/appointments") {
      if (this.slotTaken) {
        this.slotTaken = false;
        return [409, {}];
      }
      this.bookings.push(body);
      const member = this.family.find((f) => f.id === body.patientId);
      this.appointments.push({ id: `m${this.appointments.length}`, startAt: body.startAt ?? "", status: "BOOKED", patientId: member?.id, patientName: member?.fullName });
      return [200, { id: "m0" }];
    }
    const [, id, action] = /^POST \/my-care\/appointments\/(\w+)\/(reschedule|cancel)$/.exec(call) ?? [];
    const found = this.appointments.find((a) => a.id === id);
    if (!found) return [404, {}];
    if (action === "cancel") found.status = "CANCELLED";
    else found.startAt = body.startAt ?? "";
    return [204, undefined];
  }

  /** For tests that play the staff. */
  callToken(id: string) {
    this.called.add(id);
  }

  private queue() {
    const waits = this.appointments.filter((a) => a.status !== "CANCELLED" && dayInZone(a.startAt) === dayInZone(new Date().toISOString()));
    return waits.map((a, index) => {
      const status = a.status === "COMPLETED" ? "DONE" : this.called.has(a.id) ? "CALLED" : "WAITING";
      return { appointmentId: a.id, doctorId: "d1", number: index + 1, status, ahead: 0, calledAt: null };
    });
  }

  private async handle(route: Route) {
    const request = route.request();
    const headers = {
      // One of the two servers in playwright.config.ts
      "Access-Control-Allow-Origin": request.headers().origin?.endsWith(":3101") ? "http://localhost:3101" : "http://localhost:3100",
      "Access-Control-Allow-Credentials": "true",
      "Access-Control-Allow-Headers": "authorization,content-type,idempotency-key",
      "Access-Control-Allow-Methods": "GET,POST,PUT,PATCH,DELETE",
    };
    if (request.method() === "OPTIONS") {
      return route.fulfill({ status: 204, headers });
    }
    const url = new URL(request.url());
    if (url.pathname === "/api/v1/receptionist/urgent/stream" || url.pathname === "/api/v1/receptionist/live/stream") {
      // A real stream stays open; this one ends at once, and the page opens it again.
      if (url.pathname.includes("urgent")) this.urgentStreams++;
      else this.liveStreams++;
      return route.fulfill({ status: 200, headers: { ...headers, "Content-Type": "text/event-stream" }, body: "event:ready\ndata:{}\n\n" });
    }
    const body = (request.postDataJSON() ?? {}) as Record<string, string>;
    this.calls.push(`${request.method()} ${url.pathname.replace("/api/v1", "")}`);
    const [status, json] = await this.respond(`${request.method()} ${url.pathname.replace("/api/v1", "")}`, body, url, request.headers().authorization);
    return route.fulfill({ status, headers, json });
  }

  private async respond(call: string, body: Record<string, string>, url: URL, authorization?: string): Promise<[number, unknown]> {
    switch (call) {
      case "POST /auth/login":
        if (body.password === "correct-password" && this.secondStep) return [202, { step: this.secondStep, challenge: "c1", expiresIn: 600 }];
        return body.password === "correct-password" ? this.issue() : [401, { detail: "Invalid email or password" }];
      case "POST /auth/mfa/verify":
        if (body.code === "AAAA-BBBB") return [202, { step: "SETUP", challenge: "c2", expiresIn: 600 }];
        return body.code === "123456" ? this.issue() : [400, { detail: "The code is wrong or was already used" }];
      case "POST /auth/mfa/setup":
        return [200, { secret: "ABCDEFGHIJKLMNOP", uri: "otpauth://totp/Niva:user?secret=ABCDEFGHIJKLMNOP&issuer=Niva" }];
      case "POST /auth/mfa/setup/confirm":
        return [200, { session: this.issue()[1], recoveryCodes: ["CCCC-DDDD", "EEEE-FFFF"] }];
      case "POST /auth/refresh":
        return this.refresh();
      case "POST /auth/logout":
        this.cookie = undefined;
        return [200, {}];
      case "POST /auth/password-reset":
        return [202, undefined];
      case "POST /auth/password-reset/confirm":
        return body.token === "good" ? [204, undefined] : [400, { detail: "This link is invalid, expired or already used. Request a new one." }];
      case "POST /invites/accept":
        return body.token === "good" ? [201, { email: "new@city.test" }] : [400, { detail: "The invitation is invalid or has expired" }];
    }
    if (call === "GET /public/hospitals/city-general/blood-banks") return [200, this.banks];
    if (call.startsWith("GET /public/hospitals/")) {
      return call.endsWith("/city-general") ? [200, { name: "City General", language: "ENGLISH", countryCodes: ["+91"], demoPatients: this.demoPatients }] : [404, { detail: "Online chat for this hospital not found" }];
    }
    if (call === "POST /public/hospitals/city-general/verifications") {
      this.verifying.push(body);
      return [202, { id: "v1", resendAfter: 60 }];
    }
    if (call === "POST /public/hospitals/city-general/verifications/v1/confirm") {
      this.confirmations.push(body);
      if (body.code !== "123456") return [400, { detail: "The code is wrong or no longer valid" }];
      this.remembered ||= Boolean(body.remember);
      this.patientTokenExpired = false;
      return [200, { token: "patient", expiresIn: 3600, conversationId: "c1" }];
    }
    if (call === "POST /public/hospitals/city-general/session/resume") {
      this.resumes.push(body);
      if (!this.remembered) return [204, undefined];
      this.patientTokenExpired = false;
      if (body.newConversation) this.transcript = [];
      return [200, { token: "patient", expiresIn: 3600, conversationId: "c1" }];
    }
    if (call === "POST /public/hospitals/city-general/session/demo") {
      if (this.demoFails || !this.demoPatients.some((patient) => patient.id === body.patient)) return [404, { detail: "Demo patient not found" }];
      this.demoSignIns.push(body);
      this.remembered = true;
      this.patientTokenExpired = false;
      this.agreed = false;
      this.transcript = [];
      return [200, { token: "patient", expiresIn: 3600, conversationId: `c${this.demoSignIns.length}` }];
    }
    if (call === "POST /public/hospitals/city-general/session/end") {
      this.remembered = false;
      return [204, undefined];
    }
    if (call === "GET /patient-chat/conversation") {
      if (authorization !== "Bearer patient" || this.patientTokenExpired) return [401, {}];
      return [200, { language: "ENGLISH", status: "ACTIVE", agreed: this.agreed && this.transcript.length > 0, messages: this.transcript, calls: this.callsOffered }];
    }
    if (call === "POST /patient-chat/calls") {
      if (authorization !== "Bearer patient" || this.patientTokenExpired) return [401, {}];
      this.callsStarted++;
      return this.callAnswer;
    }
    if (call === "POST /patient-chat/consent") {
      this.agreed = body.noticeVersion === "2026-12";
      return this.agreed ? [204, undefined] : [400, {}];
    }
    if (call === "POST /patient-chat/messages") {
      if (authorization !== "Bearer patient" || this.patientTokenExpired) return [401, {}];
      if (!this.agreed) return [409, {}];
      this.chat.push(body.message ?? "");
      this.transcript.push({ author: "CALLER", content: body.message, source: null });
      if (body.message === "visiting hours") this.transcript.push({ author: "ASSISTANT", content: "From four to six", source: null });
      if (body.message === "chest pain") return [200, { reply: "Please call 112", awaitingConfirmation: false, status: "HANDOFF", emergency: true }];
      if (body.message === "visiting hours") {
        const quote = "Visitors are welcome from 16:00 to 18:00.";
        return [200, { reply: "From four to six", awaitingConfirmation: false, status: "ACTIVE", emergency: false, source: { title: "Visiting rules", quote } }];
      }
      const asks = this.chat.length === 1;
      return [200, { emergency: false, reply: asks ? "ಬುಕ್ ಮಾಡಲೇ?" : "ಬುಕ್ ಆಗಿದೆ", awaitingConfirmation: asks, status: this.chat.length === 3 ? "HANDOFF" : "ACTIVE" }];
    }
    if (call.includes(" /my-care/")) {
      if (authorization !== "Bearer patient" || this.patientTokenExpired) return [401, {}];
      return this.myCare(call, body, url);
    }
    if (!authorization?.startsWith("Bearer t")) {
      return [401, {}];
    }
    if (call === "POST /auth/password") return body.currentPassword === "correct-password" ? this.issue() : [400, { detail: "The current password is wrong" }];
    if (call === "GET /hospital") return [200, { id: "h1", name: "City General", slug: "city-general", timeZone: ZONE, language: this.language, demo: this.demo }];
    if (call === "POST /medicine-reminders/patients/lookup") {
      const holder = this.patients.find((p) => p.phone === body.phone);
      return [200, holder ? [{ id: holder.id, fullName: holder.fullName, relationship: null }, ...this.family] : []];
    }
    if (call === "GET /medicine-reminders") return [200, this.reminders.filter((r) => r.patientId === url.searchParams.get("patientId"))];
    if (call === "POST /medicine-reminders") {
      const input = body as unknown as { patientId: string; medicine: string; instructions?: string; times: string[]; startDate: string; endDate: string };
      if (input.times.length === 0) return [400, { detail: "Give from 1 to 6 times of the day" }];
      const today = dayInZone(new Date().toISOString());
      const doses = input.startDate === today ? input.times.map((time) => ({ dueAt: new Date(`${today}T${time}:00+05:30`).toISOString(), takenAt: null })) : [];
      this.reminders.unshift({ id: `r${this.reminders.length}`, ...input, instructions: input.instructions ?? null, stopped: false, createdByName: "Nurse Lata", createdAt: new Date().toISOString(), doses });
      return [201, this.reminders[0]];
    }
    const stopping = /^POST \/medicine-reminders\/(\w+)\/stop$/.exec(call);
    if (stopping) {
      const reminder = this.reminders.find((r) => r.id === stopping[1]);
      if (!reminder) return [404, {}];
      reminder.stopped = true;
      return [200, reminder];
    }
    if (call === "GET /messaging/whatsapp") return this.role === "HOSPITAL_ADMIN" ? [200, this.whatsApp] : [403, {}];
    if (call === "PUT /messaging/whatsapp") {
      const number = String(body.number ?? "").replace(/[\s-]/g, "");
      if (!/^\+[1-9]\d{7,14}$/.test(number)) return [400, { detail: "Give the WhatsApp number with its country code, such as +919876543210" }];
      if (number !== this.whatsApp.number) Object.assign(this.whatsApp, { checkResult: null, checkedAt: null });
      Object.assign(this.whatsApp, { number, enabled: String(body.enabled) === "true" });
      return [200, this.whatsApp];
    }
    if (call === "POST /messaging/whatsapp/check") {
      Object.assign(this.whatsApp, { checkResult: this.whatsApp.provider === "LIVE" ? "READY" : "NOT_LIVE", checkedAt: new Date().toISOString() });
      return [200, this.whatsApp];
    }
    if (call === "GET /messaging/telegram") return this.role === "HOSPITAL_ADMIN" ? [200, this.telegram] : [403, {}];
    if (call === "PUT /messaging/telegram") {
      const token = String(body.token ?? "").trim();
      const bot = /^(\d+):[\w-]{30,}$/.exec(token);
      if (!bot) return [400, { detail: "Telegram doesn't know this token. Copy it again from BotFather." }];
      this.telegramToken = token;
      Object.assign(this.telegram, { username: `simulated_${bot[1]}_bot`, enabled: String(body.enabled) === "true", checkResult: "NOT_LIVE", checkedAt: new Date().toISOString() });
      return [200, this.telegram];
    }
    if (call === "POST /messaging/telegram/check") {
      if (!this.telegram.username) return [409, { detail: "Enter the bot's token first" }];
      Object.assign(this.telegram, { checkResult: this.telegram.live ? "READY" : "NOT_LIVE", checkedAt: new Date().toISOString() });
      return [200, this.telegram];
    }
    if (call === "GET /messaging/simulator/replies" || call === "POST /messaging/simulator/messages") {
      if (!this.simulator) return [404, { detail: "Simulator not found" }];
      const messenger = call.startsWith("GET") ? url.searchParams.get("messenger") ?? "" : String(body.messenger);
      const open = messenger === "WHATSAPP" ? this.whatsApp.enabled : this.telegram.enabled;
      if (!open) return [409, { detail: `Set up and switch on ${messenger} in the settings first` }];
      if (call.startsWith("GET")) return [200, this.simulated[messenger]];
      this.simulate(messenger, body.text === undefined ? null : String(body.text), body.sharedPhone === undefined ? null : String(body.sharedPhone));
      return [202, {}];
    }
    if (call === "GET /messaging/outbox") {
      const [status, channel] = [url.searchParams.get("status"), url.searchParams.get("channel")];
      const items = this.outbox.filter((m) => (!status || m.status === status) && (!channel || m.channel === channel));
      return [200, { items, page: 0, size: 20, totalItems: items.length, totalPages: 1 }];
    }
    if (call === "GET /blood/donors") {
      const group = url.searchParams.get("bloodGroup");
      return [200, this.donors.filter((d) => !group || d.bloodGroup === group).map((d) => ({ ...d, phone: mask(d.phone) }))];
    }
    if (call === "POST /blood/donors") {
      if (String(body.consent) !== "true") return [400, { detail: "Consent is needed", errors: { consent: "must be true" } }];
      const input = body as unknown as { fullName: string; phone: string; bloodGroup: string; district: string; sharePhone: boolean };
      this.donors.unshift({ id: `bd${this.donors.length}`, ...input, active: true, self: false, consentAt: new Date().toISOString(), timesShared: 0 });
      return [201, this.donors[0]];
    }
    const withdrawing = /^POST \/blood\/donors\/(\w+)\/withdraw$/.exec(call);
    if (withdrawing) {
      const donor = this.donors.find((d) => d.id === withdrawing[1]);
      if (!donor) return [404, {}];
      donor.active = false;
      return [200, { ...donor, phone: mask(donor.phone) }];
    }
    if (call === "GET /blood/banks") return [200, this.banks];
    if (call === "PUT /blood/banks") {
      if (this.role !== "HOSPITAL_ADMIN") return [403, { detail: "Only hospital admins import blood banks" }];
      const input = body as unknown as { source: string; banks: Omit<Bank, "id" | "source">[] };
      this.banks = input.banks.map((bank, i) => ({ id: `bb${i}`, ...bank, phone: bank.phone ?? null, latitude: bank.latitude ?? null, longitude: bank.longitude ?? null, source: input.source }));
      return [200, this.banks];
    }
    if (call === "PUT /hospital/language") {
      this.language = body.language ?? "";
      return [200, { id: "h1", name: "City General", slug: "city-general", timeZone: ZONE, language: this.language, demo: this.demo }];
    }
    if (call === "GET /doctors") return [200, [{ id: "d1", departmentId: "dep", userId: null, fullName: "Dr. Meera Rao", specialization: "Cardiology", consultationMinutes: 30, active: true }]];
    if (call === "GET /appointments") return [200, this.appointments.filter((a) => dayInZone(a.startAt) === url.searchParams.get("from")).map(maskAppointment)];
    if (call === "GET /queue") return [200, this.queue()];
    const calling = /^POST \/queue\/(?:doctors\/d1\/(next)|appointments\/(\w+)\/call)$/.exec(call);
    if (calling) {
      const ticket = this.queue().find((t) => (calling[1] ? t.status === "WAITING" : t.appointmentId === calling[2]));
      if (!ticket) return [409, { detail: "Nobody is waiting" }];
      this.called.add(ticket.appointmentId);
      return [200, { ...ticket, status: "CALLED" }];
    }
    if (call === "GET /doctors/d1/slots") {
      const taken = new Set(this.appointments.filter((a) => a.status === "BOOKED").map((a) => a.startAt));
      const day = url.searchParams.get("from") ?? "";
      return [200, HOURS.map((hour) => slot(day, hour)).filter((s) => !taken.has(s.startAt))];
    }
    if (call === "POST /patients/search") {
      const items = this.patients.filter((p) => p.fullName.toLowerCase().includes((body.query ?? "").toLowerCase()));
      return [200, { items: items.map(maskPatient), page: 0, size: 6, totalItems: items.length, totalPages: 1 }];
    }
    const revealDonor = /^POST \/blood\/donors\/(\w+)\/reveal$/.exec(call);
    if (revealDonor) {
      if (!body.reason) return [400, { detail: "Say why", errors: { reason: "must not be null" } }];
      const donor = this.donors.find((d) => d.id === revealDonor[1]);
      if (!donor) return [404, {}];
      this.reveals.push({ id: donor.id, reason: String(body.reason) });
      return [200, { phone: donor.phone }];
    }
    const reveal = /^POST \/(patients|receptionist\/callbacks|receptionist\/sessions)\/(\w+)\/reveal$/.exec(call);
    if (reveal) {
      if (!body.reason) return [400, { detail: "Say why", errors: { reason: "must not be null" } }];
      const [, kind, id = ""] = reveal;
      const patient = this.patients.find((p) => p.id === id);
      const phone = kind === "patients" ? patient?.phone : kind === "receptionist/callbacks" ? this.callbacks.find((c) => c.id === id)?.phone : [...this.urgent, ...this.live].find((c) => c.id === id)?.callerPhone;
      if (phone === undefined) return [404, {}];
      this.reveals.push({ id, reason: String(body.reason) });
      return [200, patient && kind === "patients" ? { phone: patient.phone, contactPhone: patient.contactPhone, dateOfBirth: patient.dateOfBirth } : { phone }];
    }
    if (call === "POST /appointments") {
      this.appointments.push({
        id: `a${this.appointments.length}`, patientId: body.patientId, patientName: "Asha Verma", patientPhone: "+919876543210",
        doctorId: "d1", doctorName: "Dr. Meera Rao", departmentId: "dep", departmentName: "Heart", startAt: body.startAt ?? "",
        endAt: new Date(Date.parse(body.startAt ?? "") + 1_800_000).toISOString(), status: "BOOKED", source: "STAFF",
        reason: body.reason ?? null, cancelReason: null,
      }); // prettier-ignore
      return [201, maskAppointment(this.appointments.at(-1))];
    }
    const change = /^POST \/appointments\/(\w+)\/(cancel|complete)$/.exec(call);
    if (change) {
      const found = this.appointments.find((a) => a.id === change[1]);
      if (found) found.status = change[2] === "cancel" ? "CANCELLED" : "COMPLETED";
      return [200, found];
    }
    const family = /^(GET|POST) \/patients\/(\w+)\/family$/.exec(call);
    if (family) {
      const holder = this.patients.find((p) => p.id === family[2]);
      if (!holder) return [404, {}];
      if (family[1] === "POST") {
        if (String(body.consent) !== "true") return [400, { detail: "Consent is needed", errors: { consent: "must be true" } }];
        const member = { ...patient(`p${this.patients.length + 1}`, body.fullName ?? "", null), contactPhone: holder.phone, guardianId: holder.id, guardianName: holder.fullName, relationship: body.relationship ?? null };
        this.patients.push(member);
        return [201, maskPatient(member)];
      }
      return [200, [holder, ...this.patients.filter((p) => p.guardianId === holder.id)].map(maskPatient)];
    }
    if (call === "GET /patients/p1/export") return [200, { patient: this.patients[0], records: { appointments: [] } }];
    if (call === "POST /patients/p1/anonymize") {
      if (this.appointments.some((a) => a.status === "BOOKED")) return [409, { detail: "The patient has upcoming appointments. Cancel them first." }];
      this.patients.length = 0;
      return [204, undefined];
    }
    if (call === "GET /access-log") {
      const matches = (name: string, key: string) => (e: Record<string, unknown>) => !url.searchParams.get(name) || e[key] === url.searchParams.get(name);
      const items = this.accessLog.filter(matches("patientId", "patientId")).filter(matches("actorId", "actorId")).filter(matches("action", "action")).filter(matches("reason", "reason"));
      return [200, { items, page: 0, size: 50, totalItems: items.length, totalPages: 1 }];
    }
    if (call === "GET /information") return [200, this.documents];
    if (call === "POST /information") {
      if (this.documents.some((d) => d.title === body.title)) return [409, { detail: "A document with this title already exists" }];
      this.documents.push({ id: `k${this.documents.length}`, updatedAt: new Date().toISOString(), ...body });
      return [201, this.documents.at(-1)];
    }
    const document = /^(GET|PUT|DELETE) \/information\/(\w+)$/.exec(call);
    if (document) {
      const index = this.documents.findIndex((d) => d.id === document[2]);
      if (document[1] === "DELETE") this.documents.splice(index, 1);
      if (document[1] === "PUT") Object.assign(this.documents[index] ?? {}, body);
      return document[1] === "DELETE" ? [204, undefined] : [200, this.documents[index]];
    }
    if (call === "GET /receptionist/callbacks") return [200, { items: this.callbacks.map((c) => ({ ...c, phone: mask(c.phone) })), page: 0, size: 20, totalItems: this.callbacks.length, totalPages: 1 }];
    const closed = /^POST \/receptionist\/callbacks\/(\w+)\/close$/.exec(call);
    if (closed) {
      this.callbacks = this.callbacks.filter((c) => c.id !== closed[1]);
      return [200, {}];
    }
    if (call === "GET /receptionist/urgent") return [200, this.urgent.map(maskSession)];
    const care = this.care(call, body);
    if (care) return care;
    const urgent = /^(GET|POST) \/receptionist\/urgent\/(\w+)(?:\/(take-over|end))?$/.exec(call);
    if (urgent) {
      const found = this.urgent.find((s) => s.id === urgent[2]) ?? (urgent[3] === "take-over" ? this.live.find((s) => s.id === urgent[2]) : undefined);
      if (!found) return [404, {}];
      if (urgent[3] === "take-over") Object.assign(found, { status: "HANDOFF", takenOverBy: "u1", takenOverAt: new Date().toISOString() });
      if (urgent[3] === "end") {
        found.status = "ENDED";
        this.urgent = this.urgent.filter((s) => s !== found);
      }
      if (urgent[3]) return [200, maskSession(found)];
      const at = String(found.urgencyRaisedAt);
      const messages = [
        { author: "CALLER", content: "मेरे पिता बेहोश हो गए हैं", source: null, createdAt: at },
        { author: "ASSISTANT", content: "यह आपातकालीन स्थिति हो सकती है। कृपया तुरंत 112 पर कॉल करें।", source: null, createdAt: at },
      ];
      return [200, { session: maskSession(found), messages, consent: null, urgencySummary: "Urgency HIGH: unconscious. Language: Hindi. The caller wrote: मेरे पिता बेहोश हो गए हैं" }];
    }
    if (call === "GET /dev-tools/services") {
      const service = (name: string, mode: string, missingSettings: string[], detail: string | null) => ({ name, purpose: `What ${name} does`, mode, missingSettings, detail });
      return [200, {
        services: [service("AI receptionist", "SIMULATED", ["NIVA_AI_LLM_PROVIDER"], "A fixed script answers instead of a language model."), service("SMS", "LIVE", [], "Through Twilio"), service("Voice calls", "OFF", ["NIVA_LIVEKIT_URL"], "Patients can't call.")],
        simulators: this.simulator, apiDocs: false,
      }]; // prettier-ignore
    }
    if (call === "GET /receptionist/audit") {
      const items = this.toolCalls;
      return [200, { items, page: 0, size: 20, totalItems: items.length, totalPages: 1 }];
    }
    if (call === "GET /receptionist/response-times") {
      const days = Number(url.searchParams.get("days") ?? 7);
      const measure = (answered: number, median: number | null, waiting: number) => ({ answered, medianSeconds: median, slowestTenthSeconds: median && median * 3, waiting });
      return [200, { days, careTaken: measure(4 * days, 240, 1), careResolved: measure(3 * days, 3900, 2), callbacksClosed: measure(0, null, 0) }];
    }
    if (call === "GET /receptionist/workload") {
      if (this.role !== "RECEPTIONIST" && this.role !== "HOSPITAL_ADMIN") return [403, { detail: "Not allowed" }];
      return [200, { live: this.live.filter((s) => s.status !== "ENDED").length, callbacks: this.callbacks.length, handovers: this.handovers }];
    }
    if (call === "GET /receptionist/live") return [200, this.live.filter((s) => s.status !== "ENDED").map(maskSession)];
    const watched = this.live.find((s) => call === `GET /receptionist/sessions/${s.id}`);
    if (watched) return [200, { session: maskSession(watched), messages: (this.liveMessages[watched.id] ?? []).map((m) => ({ ...m, source: null, createdAt: new Date().toISOString() })) }];
    if (call.startsWith("GET /receptionist/sessions/")) return [200, { session: this.session("ACTIVE"), messages: [] }];
    if (call === "GET /receptionist/sessions") return [200, { items: [], page: 0, size: 20, totalItems: 0, totalPages: 0 }];
    if (call === "GET /receptionist/settings") return [200, { enabled: true, widgetEnabled: true, language: "HINDI", transcriptRetentionDays: 30 }];
    if (call === "POST /receptionist/sessions") return [201, this.session("ACTIVE")];
    if (call === "POST /receptionist/sessions/s1/messages") {
      this.chat.push(body.message ?? "");
      const asks = this.chat.length === 1;
      return [200, { reply: asks ? "कृपया पुष्टि करें (हाँ/नहीं)" : "बुक हो गया है", intent: "BOOK", awaitingConfirmation: asks, status: "ACTIVE", changedAppointmentId: null }];
    }
    return [404, { detail: `Not simulated: ${call}` }];
  }

  private care(call: string, body: Record<string, string>): [number, unknown] | undefined {
    const carers = [
      { id: "u1", displayName: "Test User", role: this.role, onDutySince: this.onDuty },
      { id: "u2", displayName: "Rohan Das", role: "RECEPTIONIST", onDutySince: null },
    ];
    if (call === "GET /care/cases") return [200, this.cases.filter((c) => c.state !== "RESOLVED")];
    if (call.startsWith("GET /care/cases/resolved")) {
      const items = this.cases.filter((c) => c.state === "RESOLVED");
      return [200, { items, page: 0, size: 50, totalItems: items.length, totalPages: 1 }];
    }
    if (call === "GET /care/carers") return [200, carers];
    if (call === "PUT /care/duty") {
      this.onDuty = String(body.onDuty) === "true" ? new Date().toISOString() : null;
      return [200, this.care("GET /care/carers", {})?.[1]];
    }
    const match = /^(GET|POST) \/care\/cases\/(\w+)(?:\/(take|hand-over|resolve))?$/.exec(call);
    if (!match) return undefined;
    const found = this.cases.find((c) => c.id === match[2]);
    if (!found) return [404, {}];
    const history = (this.history[found.id] ??= [{ type: "OPENED", actorId: null, actorName: null, toUser: null, toUserName: null, urgency: found.urgency, at: found.openedAt }]);
    const at = new Date().toISOString();
    if (match[3] === "take") {
      Object.assign(found, { state: "TAKEN", assignedTo: "u1", assignedToName: "Test User", assignedAt: at });
      history.push({ type: "TAKEN", actorId: "u1", actorName: "Test User", toUser: null, toUserName: null, urgency: found.urgency, at });
    }
    if (match[3] === "hand-over") {
      const to = carers.find((c) => c.id === body.userId);
      Object.assign(found, { assignedTo: to?.id, assignedToName: to?.displayName });
      history.push({ type: "HANDED_OVER", actorId: "u1", actorName: "Test User", toUser: to?.id, toUserName: to?.displayName, urgency: found.urgency, at });
    }
    if (match[3] === "resolve") {
      Object.assign(found, { state: "RESOLVED", resolvedBy: "u1", resolvedByName: "Test User", resolvedAt: at, outcome: body.outcome });
      this.notes[found.id] = body.note ?? null;
      history.push({ type: "RESOLVED", actorId: "u1", actorName: "Test User", toUser: null, toUserName: null, urgency: found.urgency, at });
    }
    if (match[3]) return [200, found];
    return [200, { careCase: found, history, outcomeNote: this.notes[found.id] ?? null }];
  }

  private notes: Record<string, string | null> = {};

  /** Like the real one: using a token that was already exchanged ends the session. */
  private async refresh(): Promise<[number, unknown]> {
    const presented = this.cookie;
    if (presented === undefined) return [401, {}];
    if (this.refreshing) this.reuseDetected = true;
    this.refreshing = true;
    this.refreshes++;
    await new Promise((resolve) => setTimeout(resolve, 150));
    this.refreshing = false;
    if (presented !== this.current || this.reuseDetected) {
      this.cookie = undefined;
      return [401, {}];
    }
    return this.issue();
  }

  private issue(): [number, unknown] {
    this.cookie = ++this.current;
    const user = { id: "u1", email: "user@city.test", displayName: "Test User", role: this.role, hospitalId: this.role === "PLATFORM_ADMIN" ? null : "h1" };
    return [200, { accessToken: `t${this.current}`, tokenType: "Bearer", expiresIn: 900, user }];
  }

  /** As the backend answers, much shortened: the notice first, the assistant after YES, a number on Telegram. */
  private simulate(messenger: string, text: string | null, sharedPhone: string | null) {
    const telegram = messenger === "TELEGRAM";
    const replies = (this.simulated[messenger] ??= []);
    const reply = (answer: string) =>
      replies.push({ text: answer, asksForContact: telegram && this.simulatorAgreed.has(messenger) && !this.simulatorShared, at: new Date().toISOString() });
    if (sharedPhone) {
      this.simulatorShared = true;
      reply("Thank you, your number is confirmed. You can now ask about your appointments.");
    } else if (!this.simulatorAgreed.has(messenger)) {
      if (text?.trim().toUpperCase() === "YES") {
        this.simulatorAgreed.add(messenger);
        reply("Thank you. How can I help you?" + (telegram ? " To see or book your appointments, first share your number with the button below." : ""));
      } else {
        reply("Hello! This is the automatic assistant of City General. It is an AI: it can make mistakes and gives no medical advice. In an emergency, call 108. The hospital keeps your messages. Reply YES to continue. For another language, write HINDI or KANNADA.");
      }
    } else {
      reply("We are open from 8 am to 8 pm.");
    }
  }

  private session(status: string) {
    const now = new Date().toISOString();
    return { id: "s1", channel: "STAFF", medium: "WEB", callerPhone: null, language: "HINDI", status, lastIntent: null, handoffReason: null, messageCount: 0, startedBy: "u1", startedAt: now, lastActivityAt: now, endedAt: null, urgency: "NONE", urgencySigns: [], urgencyRaisedAt: null, takenOverBy: null, takenOverAt: null };
  }
}

/** As the backend shows numbers to staff: the last four digits. */
function mask(phone: unknown) {
  if (typeof phone !== "string") return phone;
  let keep = 4;
  return [...phone].reverse().map((c) => (/\d/.test(c) ? (keep-- > 0 ? c : "•") : c)).reverse().join("");
}

function maskPatient<T extends { phone: unknown; contactPhone: unknown; dateOfBirth: unknown }>(p: T) {
  const born = typeof p.dateOfBirth === "string" ? Number(p.dateOfBirth.slice(0, 4)) : null;
  return { ...p, phone: mask(p.phone), contactPhone: mask(p.contactPhone), dateOfBirth: null, birthYear: born, masked: true };
}

function maskAppointment<T extends object>(a: T | undefined) {
  return a && { ...a, patientPhone: mask((a as { patientPhone?: unknown }).patientPhone) };
}

function maskSession<T extends object>(s: T) {
  return { ...s, callerPhone: mask((s as { callerPhone?: unknown }).callerPhone) };
}

function patient(id: string, fullName: string, phone: string | null) {
  return { id, fullName, phone, email: null, dateOfBirth: null as string | null, gender: null, notes: null, language: null, contactPhone: phone, guardianId: null as string | null, guardianName: null as string | null, relationship: null as string | null };
}

function slot(day: string, hour: number) {
  const start = Date.parse(`${day}T${String(hour).padStart(2, "0")}:00:00+05:30`);
  return { startAt: new Date(start).toISOString(), endAt: new Date(start + 1_800_000).toISOString() };
}

const dayInZone = (instant: string) => new Intl.DateTimeFormat("en-CA", { timeZone: ZONE, dateStyle: "short" }).format(new Date(instant));
