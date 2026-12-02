const configuredApiBaseUrl = import.meta.env.VITE_API_BASE_URL?.trim().replace(/\/$/, "");
if (!configuredApiBaseUrl && import.meta.env.PROD) {
  throw new Error(
    "VITE_API_BASE_URL is not configured for production build; refusing to fall back to localhost."
  );
}

export const API_BASE_URL = configuredApiBaseUrl || "http://localhost:8000";

export class ApiError extends Error {
  code?: string;
  status: number;
  /** Seconds from the Retry-After header (HTTP 429), when present. */
  retryAfterSeconds?: number;

  constructor(message: string, status: number, code?: string) {
    super(message);
    this.status = status;
    this.code = code;
  }
}

async function toApiError(response: Response): Promise<ApiError> {
  let message = `API request failed with status ${response.status}`;
  let code: string | undefined;
  try {
    const errBody = (await response.json()) as { error?: { code?: string; message?: string } };
    if (errBody?.error?.message) message = errBody.error.message;
    code = errBody?.error?.code;
  } catch {
    // Keep default message
  }
  const error = new ApiError(message, response.status, code);
  const retryAfter = Number(response.headers.get("Retry-After"));
  if (response.status === 429 && Number.isFinite(retryAfter) && retryAfter > 0) error.retryAfterSeconds = retryAfter;
  return error;
}

async function request<T>(method: "GET" | "POST" | "PATCH", path: string, body?: unknown): Promise<T> {
  const response = await fetch(`${API_BASE_URL}${path}`, {
    method,
    headers: {
      Accept: "application/json",
      ...(body !== undefined ? { "Content-Type": "application/json" } : {}),
    },
    body: body !== undefined ? JSON.stringify(body) : undefined,
  });
  if (!response.ok) throw await toApiError(response);
  return (await response.json()) as T;
}

export const apiGet = <T>(path: string) => request<T>("GET", path);
export const apiPost = <T>(path: string, body?: unknown) => request<T>("POST", path, body);
export const apiPatch = <T>(path: string, body: unknown) => request<T>("PATCH", path, body);

/** Binary download (e.g. the invoice PDF). */
export async function apiGetBlob(path: string): Promise<Blob> {
  const response = await fetch(`${API_BASE_URL}${path}`);
  if (!response.ok) throw await toApiError(response);
  return response.blob();
}

export function apiUploadFile<T>(
  path: string,
  file: File,
  onProgress?: (percent: number) => void
): Promise<T> {
  return new Promise((resolve, reject) => {
    const xhr = new XMLHttpRequest();
    xhr.open("POST", `${API_BASE_URL}${path}`);

    xhr.upload.onprogress = (event) => {
      if (event.lengthComputable && onProgress) {
        onProgress(Math.round((event.loaded / event.total) * 100));
      }
    };

    xhr.onload = () => {
      try {
        const parsed = JSON.parse(xhr.responseText || "{}") as T & {
          error?: { code?: string; message?: string };
        };
        if (xhr.status >= 200 && xhr.status < 300) {
          resolve(parsed);
        } else {
          reject(
            new ApiError(
              parsed?.error?.message || `Upload failed with status ${xhr.status}`,
              xhr.status,
              parsed?.error?.code
            )
          );
        }
      } catch {
        reject(new ApiError(`Upload failed with status ${xhr.status}`, xhr.status));
      }
    };

    xhr.onerror = () => {
      reject(
        new ApiError(
          "Server is waking up or unreachable. On free-tier hosting, please wait 30-60 seconds and retry.",
          0,
          "SERVER_UNAVAILABLE"
        )
      );
    };

    const formData = new FormData();
    formData.append("file", file);
    xhr.send(formData);
  });
}
