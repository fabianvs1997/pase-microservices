import { describe, expect, it } from 'vitest';
import { ALL_STATUSES, allowedTransitions, canTransition, isTerminal } from './orderStatus';

// Debe coincidir con OrderStatus.java de order-service.
describe('máquina de estados de la orden', () => {
  it.each([
    ['CREATED', 'IN_TRANSIT'],
    ['CREATED', 'CANCELLED'],
    ['IN_TRANSIT', 'DELIVERED'],
    ['IN_TRANSIT', 'CANCELLED'],
  ] as const)('permite %s → %s', (from, to) => {
    expect(canTransition(from, to)).toBe(true);
  });

  it.each([
    ['CREATED', 'DELIVERED'],
    ['CREATED', 'CREATED'],
    ['IN_TRANSIT', 'CREATED'],
    ['DELIVERED', 'CANCELLED'],
    ['CANCELLED', 'IN_TRANSIT'],
  ] as const)('rechaza %s → %s', (from, to) => {
    expect(canTransition(from, to)).toBe(false);
  });

  it('solo DELIVERED y CANCELLED son terminales', () => {
    expect(ALL_STATUSES.filter(isTerminal)).toEqual(['DELIVERED', 'CANCELLED']);
    expect(allowedTransitions('DELIVERED')).toEqual([]);
  });
});
