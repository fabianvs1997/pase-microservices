import type { OrderStatus } from '../api/types';

/**
 * Copia de la máquina de estados de order-service (OrderStatus.java). Solo sirve para pintar los botones
 * de transición; quien decide es el backend, que responde 409 INVALID_STATUS_TRANSITION si no se cumple.
 */
const TRANSITIONS: Record<OrderStatus, OrderStatus[]> = {
  CREATED: ['IN_TRANSIT', 'CANCELLED'],
  IN_TRANSIT: ['DELIVERED', 'CANCELLED'],
  DELIVERED: [],
  CANCELLED: [],
};

export const ALL_STATUSES: OrderStatus[] = ['CREATED', 'IN_TRANSIT', 'DELIVERED', 'CANCELLED'];

export function allowedTransitions(status: OrderStatus): OrderStatus[] {
  return TRANSITIONS[status];
}

export function canTransition(from: OrderStatus, to: OrderStatus): boolean {
  return TRANSITIONS[from].includes(to);
}

export function isTerminal(status: OrderStatus): boolean {
  return TRANSITIONS[status].length === 0;
}

export const STATUS_LABEL: Record<OrderStatus, string> = {
  CREATED: 'Creada',
  IN_TRANSIT: 'En tránsito',
  DELIVERED: 'Entregada',
  CANCELLED: 'Cancelada',
};

export const TRANSITION_LABEL: Record<OrderStatus, string> = {
  CREATED: 'Volver a creada',
  IN_TRANSIT: 'Poner en tránsito',
  DELIVERED: 'Marcar entregada',
  CANCELLED: 'Cancelar',
};
