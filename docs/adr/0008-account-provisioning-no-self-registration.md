# 0008. Accounts are provisioned; no public self-registration

**Status:** Accepted · **Date:** 2026-12-21 · Amends [0003](0003-self-issued-jwt-authentication.md)

## Context
The first identity implementation exposed `POST /api/v1/auth/register`, letting anyone create an
account. In a multi-tenant hospital system, every account must belong to a hospital and hold a
role granted by someone accountable. An open sign-up would let anyone obtain a valid token, and
it fits no tenant.

## Decision
- Remove public self-registration. Accounts are created only through `UserAccountService` by
  trusted callers.
- Every account has a role from `PLATFORM_ADMIN`, `HOSPITAL_ADMIN`, `DOCTOR` and `RECEPTIONIST`.
  Tenant roles require a `hospital_id`; `PLATFORM_ADMIN` has none. The `User` entity enforces this.
- The first platform admin is created at startup from `NIVA_BOOTSTRAP_ADMIN_EMAIL` and
  `NIVA_BOOTSTRAP_ADMIN_PASSWORD`. This is idempotent and never logs the password.
- Migration V2 disables any account created by the old endpoint (role `USER`, no hospital) and
  revokes its sessions. Nothing is deleted.
- Administrator workflows (onboarding a hospital, inviting staff) will be specified and built
  as features.

## Consequences
- No anonymous path to an authenticated session.
- A fresh installation needs the two bootstrap variables set once.
- Patient-facing login, if ever needed, is a separate, explicitly designed feature.
