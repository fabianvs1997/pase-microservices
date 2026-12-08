// Contratos de la API, copiados de los DTO de cada microservicio.

export type Role = 'USER' | 'ADMIN';
export type OrderStatus = 'CREATED' | 'IN_TRANSIT' | 'DELIVERED' | 'CANCELLED';
export type AttachmentKind = 'DOCUMENT' | 'IMAGE';

export interface AuthResponse {
  accessToken: string;
  tokenType: string;
  expiresIn: number;
}

export interface UserResponse {
  id: string;
  email: string;
  role: Role;
}

export interface Driver {
  id: string;
  name: string;
  licenseNumber: string;
  active: boolean;
}

export interface Order {
  id: string;
  status: OrderStatus;
  origin: string;
  destination: string;
  driverId: string | null;
  driverName: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface Attachment {
  id: string;
  orderId: string;
  kind: AttachmentKind;
  fileName: string;
  contentType: string;
  size: number;
  uploadedAt: string;
}

export interface Page<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

/** Cuerpo application/problem+json (RFC 9457) que devuelven los 4 servicios. */
export interface Problem {
  type?: string;
  title?: string;
  status?: number;
  detail?: string;
  instance?: string;
  code?: string;
  traceId?: string;
  timestamp?: string;
  errors?: { field: string; message: string }[];
}

export interface OrderFilter {
  status?: OrderStatus | '';
  origin?: string;
  destination?: string;
  from?: string;
  to?: string;
}
