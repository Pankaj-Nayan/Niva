/** An RFC 9457 problem returned by the backend, or a connection failure (status 0). */
export class ApiError extends Error {
  constructor(
    readonly status: number,
    message: string,
    /** Field name to message, for validation errors. */
    readonly fields: Readonly<Record<string, string>> = {},
  ) {
    super(message);
    this.name = "ApiError";
  }
}

const FALLBACK: Record<number, string> = {
  401: "Your session has ended. Log in again.",
  403: "Your role does not allow this.",
  404: "This no longer exists. Reload the page.",
  429: "Too many attempts. Wait a minute, then try again.",
};

export function toApiError(status: number, body: unknown): ApiError {
  const problem = (typeof body === "object" && body !== null ? body : {}) as Record<string, unknown>;
  const fields: Record<string, string> = {};
  if (typeof problem.errors === "object" && problem.errors !== null) {
    for (const [name, message] of Object.entries(problem.errors)) {
      fields[name] = String(message);
    }
  }
  if (Object.keys(fields).length > 0) {
    return new ApiError(status, "Check the highlighted fields.", fields);
  }
  const detail = typeof problem.detail === "string" && problem.detail ? problem.detail : undefined;
  return new ApiError(status, detail ?? FALLBACK[status] ?? "The server could not do this. Try again in a moment.");
}

export function connectionError(): ApiError {
  return new ApiError(0, "The server can't be reached. Check your connection, then try again.");
}
