import type { components } from "./schema";

type Schemas = components["schemas"];

/** The specification doesn't say which response properties can be null, so it is noted here. */
type Nullable<T, K extends keyof T> = Omit<T, K> & { [P in K]: T[P] | null };

export type Role = "PLATFORM_ADMIN" | "HOSPITAL_ADMIN" | "RECEPTIONIST" | "DOCTOR" | "NURSE";

export type User = Omit<Nullable<Schemas["UserResponse"], "hospitalId">, "role"> & { role: Role };
export type Hospital = Schemas["HospitalResponse"];
export type Workload = Schemas["WorkloadResponse"];
export type CurrentHospital = Schemas["CurrentHospitalResponse"];
export type Staff = Schemas["StaffResponse"];
export type Invite = Nullable<Schemas["InviteResponse"], "departmentId">;
export type Department = Nullable<Schemas["DepartmentResponse"], "description">;
export type Doctor = Nullable<Schemas["DoctorResponse"], "userId">;
export type InformationSummary = Schemas["DocumentSummary"];
export type InformationDocument = Schemas["DocumentResponse"];
export type WorkingHours = Schemas["WorkingHoursDto"];
export type ScheduleException = Nullable<Schemas["ExceptionResponse"], "startTime" | "endTime" | "reason">;
export type Slot = Schemas["SlotResponse"];
export type Patient = Nullable<Schemas["PatientResponse"], "phone" | "email" | "dateOfBirth" | "birthYear" | "gender" | "notes" | "language" | "contactPhone" | "guardianId" | "guardianName" | "relationship">;
export type Relationship = Schemas["FamilyMemberRequest"]["relationship"];
export type PatientInput = Schemas["PatientRequest"];
export type Appointment = Nullable<Schemas["AppointmentResponse"], "patientPhone" | "reason" | "cancelReason">;
export type ChatSession = Nullable<Schemas["SessionResponse"], "lastIntent" | "handoffReason" | "endedAt" | "callerPhone" | "startedBy" | "urgencyRaisedAt" | "takenOverBy" | "takenOverAt">;
export type Urgency = ChatSession["urgency"];
export type CareCase = Nullable<Schemas["CaseResponse"], "assignedTo" | "assignedToName" | "assignedAt" | "resolvedBy" | "resolvedByName" | "resolvedAt" | "outcome">;
export type CareEvent = Nullable<Schemas["EventResponse"], "actorId" | "actorName" | "toUser" | "toUserName">;
export type CareCaseDetails = { careCase: CareCase; history: CareEvent[]; outcomeNote: string | null };
export type CareOutcome = Schemas["ResolveRequest"]["outcome"];
export type Carer = Nullable<Schemas["Carer"], "onDutySince">;
export type QueueTicket = Nullable<Schemas["QueueTicket"], "calledAt">;
export type MyAppointment = Omit<Schemas["MyAppointmentResponse"], "token" | "patientName"> & { token: Schemas["MyTokenResponse"] | null; patientName: string | null };
export type MyCareOverview = Omit<Schemas["MyCareResponse"], "patientName" | "upcoming" | "past"> & { patientName: string | null; upcoming: MyAppointment[]; past: MyAppointment[] };
export type MyMessages = Schemas["MyMessagesResponse"];
export type DoctorChoice = Nullable<Schemas["DoctorChoice"], "specialization">;
export type AccessEntry = Nullable<Schemas["AccessEntryResponse"], "actorId" | "actorName" | "patientId" | "patientName" | "correlationId" | "reason">;
export type RevealReason = Schemas["RevealRequest"]["reason"];
export type RevealedPatient = Nullable<Schemas["RevealedPatient"], "phone" | "contactPhone" | "dateOfBirth">;
export type Callback = Nullable<Schemas["CallbackResponse"], "phone" | "closedAt" | "closedBy">;
export type ChatMessage = Nullable<Schemas["MessageResponse"], "source">;
export type ChatReply = Nullable<Schemas["ChatResponse"], "changedAppointmentId" | "source">;
export type Language = CurrentHospital["language"];
export type PublicHospital = Schemas["PublicHospitalResponse"];
export type DemoPatient = Schemas["DemoPatientChoice"];
export type PatientChatReply = Nullable<Schemas["PatientChatResponse"], "source">;
export type PatientToken = Schemas["PatientTokenResponse"];
export type PatientConversation = Omit<Schemas["ConversationResponse"], "messages"> & { messages: Nullable<Schemas["ConversationMessage"], "source">[] };
export type CallStart = Schemas["CallResponse"];
export type MyDevice = Schemas["MyDevice"];
export type MedicineDose = Nullable<Schemas["DoseResponse"], "takenAt">;
export type MedicineReminder = Omit<Nullable<Schemas["ReminderResponse"], "instructions" | "createdByName">, "doses"> & { doses: MedicineDose[] };
export type MedicinePatient = Nullable<Schemas["PatientChoice"], "relationship">;
export type MyDose = Nullable<Schemas["MyDoseResponse"], "takenAt">;
export type MyMedicine = Omit<Nullable<Schemas["MyMedicineResponse"], "instructions" | "patientName">, "doses"> & { doses: MyDose[] };
export type MyMedicines = { timeZone: string; reminders: MyMedicine[] };
export type BloodBank = Nullable<Schemas["BankResponse"], "phone" | "latitude" | "longitude">;
export type BloodDonor = Schemas["DonorResponse"];
export type BloodSearch = Omit<Schemas["BloodSearchResponse"], "banks"> & { banks: BloodBank[] };
export type WhatsAppChoice = Schemas["WhatsAppChoice"];
export type WhatsAppSettings = Nullable<Schemas["WhatsAppResponse"], "number" | "checkResult" | "checkedAt">;
export type OutboxEntry = Nullable<Schemas["OutboxResponse"], "lastError" | "sentAt" | "fallbackOf">;
export type TelegramSettings = Nullable<Schemas["TelegramResponse"], "username" | "checkResult" | "checkedAt">;
export type SimulatedReply = Schemas["SimulatedReplyResponse"];
export type MyDonor = Nullable<Schemas["MyDonorResponse"], "fullName" | "bloodGroup" | "district">;

export type ReceptionistSettings = Schemas["SettingsDto"];
