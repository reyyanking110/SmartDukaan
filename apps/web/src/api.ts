export type User = {
  id: string;
  name: string;
  email: string;
  role: string;
  businessId: string | null;
  mustChangePassword: boolean;
  csrfToken: string;
};
export type Business = {
  id: string;
  name: string;
  owner_name: string;
  email: string;
  contact: string;
  category: string;
  status: "ACTIVE" | "SUSPENDED";
  plan_name: string;
  plan_id: string;
  expires_at: string;
  created_at: string;
};
export type Plan = {
  id: string;
  name: string;
  monthly_price: number;
  max_branches: number;
  max_devices: number;
};
export type Audit = {
  id: string;
  action: string;
  created_at: string;
  business_name: string | null;
  actor_name: string;
};
export type Page<T> = {
  items: T[];
  total: number;
  page: number;
  pageSize: number;
};
export type Overview = {
  total: number;
  active: number;
  suspended: number;
  active_subscriptions: number;
  expired_subscriptions: number;
  recentBusinesses: Business[];
};
let csrf = "";
export function setCsrf(token: string) {
  csrf = token;
}
export class ApiError extends Error {
  status: number;
  constructor(message: string, status: number) {
    super(message);
    this.status = status;
  }
}
export async function api<T>(
  path: string,
  options: RequestInit = {},
): Promise<T> {
  let response: Response;
  try {
    response = await fetch(`/api/v1${path}`, {
      ...options,
      credentials: "same-origin",
      headers: {
        "Content-Type": "application/json",
        "X-CSRF-Token": csrf,
        ...options.headers,
      },
    });
  } catch {
    throw new ApiError(
      "Cannot reach the server. Check your connection and try again.",
      0,
    );
  }
  const text = await response.text();
  let data: unknown;
  try {
    data = text ? JSON.parse(text) : undefined;
  } catch {
    throw new ApiError(
      "The API is unavailable. Start the Spring Boot server and try again.",
      response.status,
    );
  }
  if (!response.ok)
    throw new ApiError(
      (data as { message?: string })?.message ||
        "The request could not be completed.",
      response.status,
    );
  return data as T;
}
export function date(value: string) {
  return new Intl.DateTimeFormat("en-PK", {
    day: "numeric",
    month: "short",
    year: "numeric",
  }).format(new Date(value));
}
export function money(value: number) {
  return new Intl.NumberFormat("en-PK", {
    style: "currency",
    currency: "PKR",
    maximumFractionDigits: 0,
  }).format(value);
}
