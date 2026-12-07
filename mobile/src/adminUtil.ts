/** Services probed through the gateway with one cheap read call each. Any HTTP answer below 500 means the service is reachable. */
export const PROBES: { label: string; path: string; q?: Record<string, any> }[] = [
  { label: 'Catalogue', path: '/api/products', q: { size: 1 } },
  { label: 'Commandes', path: '/api/orders/stats' },
  { label: 'Production', path: '/api/production-orders', q: { size: 1 } },
  { label: 'Stock', path: '/api/inventory', q: { size: 1 } },
  { label: 'Qualité / IoT', path: '/api/quality/kpis' },
  { label: 'Paiements', path: '/api/payments' },
  { label: 'Notifications', path: '/api/notifications/unread-count' },
  { label: 'Messagerie', path: '/api/comm/directory' },
  { label: 'Clients / utilisateurs', path: '/api/admin/users' },
];
export const probeState = (status: number): 'UP' | 'DOWN' => (status > 0 && status < 500 ? 'UP' : 'DOWN');

