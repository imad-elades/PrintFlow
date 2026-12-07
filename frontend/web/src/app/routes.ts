import { NoAccessPage } from './pages/no-access.page';
import { Routes, CanActivateFn, CanMatchFn, Router } from '@angular/router';
import { LandingPage } from './public/landing.page';
import { SignupPage } from './public/signup.page';
import { inject } from '@angular/core';
import { AuthService } from './auth.service';
import { DashboardPage } from './pages/dashboard.page';
import { ListPage, ListConfig } from './pages/list.page';

const EMP = ['ADMIN', 'MANAGER', 'SALES', 'PRODUCTION_MANAGER', 'OPERATOR', 'WAREHOUSE', 'QUALITY', 'MAINTENANCE'];

/** Front-end role guard (UX only: the real enforcement is in every microservice). */
const roleGuard = (roles: string[]): CanActivateFn => () => {
  const auth = inject(AuthService);
  if (auth.hasAny(...roles)) return true;
  // Not signed in (the login redirect is in progress): do nothing. Signed in without a matching role: show a page,
  // never redirect to '/' again (that guarded route would redirect to itself forever and freeze the browser tab).
  if (!auth.loggedIn) return false;
  return inject(Router).createUrlTree(['/no-access']);
};

/** A pure customer lands on the shop, not on the back-office dashboard. */
const customerHome: CanActivateFn = () => {
  const auth = inject(AuthService);
  if (auth.loggedIn && auth.hasAny('CUSTOMER') && !auth.hasAny(...EMP)) return inject(Router).createUrlTree(['/shop']);
  return true;
};

const status = (key: string) => ({ key, label: 'Statut', badge: true });
const date = (key: string, label: string) => ({ key, label, date: true });

const LISTS: Record<string, ListConfig> = {
  customers: { title: 'Clients', endpoint: '/api/customers', search: true, canCreate: ['ADMIN', 'SALES'],
    columns: [{ key: 'customerCode', label: 'Code' }, { key: 'displayName', label: 'Nom' }, { key: 'type', label: 'Type' }, { key: 'email', label: 'Email' }, { key: 'phone', label: 'Téléphone' }, { key: 'ice', label: 'ICE' }, { key: 'active', label: 'Actif' }],
    fields: [{ key: 'customerCode', label: 'Code client', required: true }, { key: 'type', label: 'Type', type: 'select', options: ['BUSINESS', 'INDIVIDUAL'], required: true }, { key: 'displayName', label: 'Nom', required: true }, { key: 'email', label: 'Email' }, { key: 'phone', label: 'Téléphone' }, { key: 'ice', label: 'ICE' }] },
  products: { title: 'Produits', endpoint: '/api/products', search: true, canCreate: ['ADMIN', 'SALES'],
    columns: [{ key: 'reference', label: 'Référence' }, { key: 'name', label: 'Nom' }, { key: 'category', label: 'Catégorie' }, { key: 'basePrice', label: 'Prix de base (MAD)' }, { key: 'active', label: 'Actif' }],
    fields: [{ key: 'reference', label: 'Référence', required: true }, { key: 'name', label: 'Nom', required: true }, { key: 'category', label: 'Catégorie', type: 'select', options: ['TSHIRT', 'HOODIE', 'POLO', 'WORKWEAR', 'CAP', 'TOTE', 'FABRIC'], required: true }, { key: 'basePrice', label: 'Prix de base', type: 'number', required: true }] },
  variants: { title: 'Variantes', endpoint: '/api/product-variants', search: true, canCreate: ['ADMIN', 'SALES'],
    columns: [{ key: 'sku', label: 'SKU' }, { key: 'size', label: 'Taille' }, { key: 'color', label: 'Couleur' }, { key: 'extraPrice', label: 'Supplément' }, { key: 'productId', label: 'Produit (id)' }],
    fields: [{ key: 'productId', label: 'Produit', type: 'ref', refEndpoint: '/api/products', refLabel: 'name', required: true }, { key: 'sku', label: 'SKU', required: true }, { key: 'size', label: 'Taille', required: true }, { key: 'color', label: 'Couleur', required: true }, { key: 'extraPrice', label: 'Supplément', type: 'number' }] },
  artworks: { title: 'Visuels à valider', endpoint: '/api/artwork-versions', defaultFilter: { status: 'PENDING' }, canCreate: ['ADMIN', 'SALES'],
    columns: [{ key: 'artworkId', label: 'Visuel (id)' }, { key: 'versionNumber', label: 'Version' }, { key: 'fileUrl', label: 'Fichier' }, status('status'), { key: 'reviewComment', label: 'Commentaire' }],
    fields: [{ key: 'artworkId', label: 'Visuel (id)', required: true }, { key: 'versionNumber', label: 'N° version', type: 'number', required: true }, { key: 'fileUrl', label: 'URL du fichier', required: true }],
    actions: [{ label: 'Approuver', method: 'POST', url: '/api/artwork-versions/{id}/approve', roles: ['ADMIN', 'SALES'], when: { status: 'PENDING' } },
              { label: 'Rejeter', method: 'POST', url: '/api/artwork-versions/{id}/reject', roles: ['ADMIN', 'SALES'], when: { status: 'PENDING' }, danger: true }] },
  quotes: { title: 'Devis', endpoint: '/api/quotes', exports: [{ label: 'Export CSV', url: '/api/documents/quotes.csv', file: 'devis.csv' }],
    columns: [{ key: 'id', label: 'Devis' }, { key: 'customerId', label: 'Client', ref: { endpoint: '/api/customers', label: 'displayName' } }, status('status'), { key: 'totalAmount', label: 'Total' }, date('validUntil', 'Valide jusqu\'au')],
    actions: [{ label: 'PDF', method: 'DOWNLOAD', url: '/api/documents/quotes/{id}.pdf', body: { file: 'devis-{id}.pdf' }, roles: ['ADMIN', 'MANAGER', 'SALES'] },
              { label: 'Envoyer', method: 'POST', url: '/api/quotes/{id}/send', roles: ['ADMIN', 'SALES'], when: { status: 'DRAFT' } },
              { label: 'Accepter → commande', method: 'POST', url: '/api/quotes/{id}/accept', roles: ['ADMIN', 'SALES'], when: { status: 'SENT' } },
              { label: 'Rejeter', method: 'POST', url: '/api/quotes/{id}/reject', roles: ['ADMIN', 'SALES'], when: { status: 'SENT' }, danger: true }] },
  orders: { title: 'Commandes', endpoint: '/api/orders', exports: [{ label: 'Export CSV', url: '/api/documents/orders.csv', file: 'commandes.csv' }], link: '/orders', statusFilter: ['DRAFT', 'CONFIRMED', 'IN_PRODUCTION', 'QUALITY_CHECK', 'READY', 'SHIPPED', 'DELIVERED', 'CANCELLED'],
    columns: [{ key: 'orderNumber', label: 'N°' }, { key: 'customerId', label: 'Client', ref: { endpoint: '/api/customers', label: 'displayName' } }, status('status'), { key: 'totalAmount', label: 'Total (MAD)' }, date('requiredDate', 'Livraison souhaitée'), date('createdAt', 'Créée le')] },
  production: { title: 'Ordres de fabrication', endpoint: '/api/production-orders', exports: [{ label: 'Export CSV', url: '/api/documents/production-orders.csv', file: 'ordres-fabrication.csv' }], link: '/production', statusFilter: ['PLANNED', 'RELEASED', 'IN_PROGRESS', 'PAUSED', 'COMPLETED', 'CANCELLED'],
    columns: [{ key: 'reference', label: 'OF' }, { key: 'orderNumber', label: 'Commande' }, status('status'), { key: 'plannedQuantity', label: 'Prévu' }, { key: 'goodQuantity', label: 'Conformes' }, { key: 'rejectedQuantity', label: 'Rebuts' }, date('dueDate', 'Échéance')] },
  workstations: { title: 'Postes de travail', endpoint: '/api/workstations', search: true, canCreate: ['ADMIN', 'PRODUCTION_MANAGER'],
    columns: [{ key: 'code', label: 'Code' }, { key: 'name', label: 'Nom' }, { key: 'machineCode', label: 'Machine' }, { key: 'active', label: 'Actif' }],
    fields: [{ key: 'code', label: 'Code', required: true }, { key: 'name', label: 'Nom', required: true }, { key: 'machineCode', label: 'Machine liée' }] },
  stocks: { title: 'Stocks', endpoint: '/api/stocks', canCreate: [], exports: [{ label: 'PDF', url: '/api/documents/stock.pdf', file: 'stock.pdf' }, { label: 'CSV', url: '/api/documents/stock.csv', file: 'stock.csv' }],
    columns: [{ key: 'sku', label: 'SKU' }, { key: 'name', label: 'Article' }, { key: 'onHand', label: 'En stock' }, { key: 'reserved', label: 'Réservé' }, { key: 'available', label: 'Disponible' }, { key: 'minThreshold', label: 'Seuil' }, { key: 'low', label: 'Stock bas', badge: true }, { key: 'unit', label: 'Unité' }] },
  materials: { title: 'Articles de stock', endpoint: '/api/materials', search: true, canCreate: ['ADMIN', 'WAREHOUSE'], canEdit: ['ADMIN', 'WAREHOUSE'], qrCode: true,
    columns: [{ key: 'sku', label: 'SKU' }, { key: 'barcode', label: 'Code-barres' }, { key: 'name', label: 'Nom' }, { key: 'category', label: 'Catégorie' }, { key: 'unit', label: 'Unité' }, { key: 'minThreshold', label: 'Seuil min' }, { key: 'onHand', label: 'En stock' }],
    fields: [{ key: 'sku', label: 'SKU', required: true }, { key: 'barcode', label: 'Code-barres (QR / EAN13)' }, { key: 'name', label: 'Nom', required: true }, { key: 'category', label: 'Catégorie', type: 'select', options: ['BLANK_GARMENT', 'INK', 'FILM', 'POWDER', 'PACKAGING', 'OTHER'], required: true }, { key: 'unit', label: 'Unité', required: true }, { key: 'minThreshold', label: 'Seuil minimum', type: 'number', required: true }] },
  movements: { title: 'Mouvements de stock', endpoint: '/api/stock-movements', canCreate: ['ADMIN', 'WAREHOUSE'],
    columns: [date('createdAt', 'Date'), { key: 'materialId', label: 'Article', ref: { endpoint: '/api/materials', label: 'name' } }, { key: 'type', label: 'Type' }, { key: 'quantity', label: 'Quantité' }, { key: 'reason', label: 'Motif' }, { key: 'createdBy', label: 'Par' }],
    fields: [{ key: 'materialId', label: 'Article', type: 'ref', refEndpoint: '/api/materials', refLabel: 'name', required: true }, { key: 'type', label: 'Type', type: 'select', options: ['RECEIPT', 'ISSUE', 'ADJUSTMENT', 'CONSUMPTION'], required: true }, { key: 'quantity', label: 'Quantité (ajustement: signée)', type: 'number', required: true }, { key: 'reason', label: 'Motif' }] },
  machines: { title: 'Machines', endpoint: '/api/machines', search: true, canCreate: ['ADMIN', 'MAINTENANCE'],
    columns: [{ key: 'code', label: 'Code' }, { key: 'name', label: 'Nom' }, { key: 'type', label: 'Type' }, status('status'), date('lastSeenAt', 'Dernier signal')],
    fields: [{ key: 'code', label: 'Code', required: true }, { key: 'name', label: 'Nom', required: true }, { key: 'type', label: 'Type' }] },
  telemetry: { title: 'Télémétrie', endpoint: '/api/telemetry', canCreate: [],
    columns: [date('recordedAt', 'Horodatage'), { key: 'machineId', label: 'Machine', ref: { endpoint: '/api/machines', label: 'name' } }, status('status'), { key: 'temperature', label: 'Temp. °C' }, { key: 'counter', label: 'Compteur' }, { key: 'speed', label: 'Vitesse' }, { key: 'cycleTimeSeconds', label: 'Cycle (s)' }] },
  events: { title: 'Événements machine', endpoint: '/api/machine-events', canCreate: [],
    columns: [date('occurredAt', 'Date'), { key: 'machineId', label: 'Machine', ref: { endpoint: '/api/machines', label: 'name' } }, { key: 'type', label: 'Type' }, { key: 'severity', label: 'Gravité', badge: true }, { key: 'message', label: 'Message' }] },
  inspections: { title: 'Inspections qualité', endpoint: '/api/quality-inspections', canCreate: [], exports: [{ label: 'Rapport PDF', url: '/api/documents/quality.pdf', file: 'qualite.pdf' }], newLink: '/quality/new',
    columns: [date('inspectedAt', 'Date'), { key: 'productionOrderId', label: 'OF (id)' }, { key: 'inspectedQuantity', label: 'Inspectés' }, { key: 'defectQuantity', label: 'Défauts' }, { key: 'result', label: 'Résultat', badge: true }, { key: 'inspector', label: 'Inspecteur' }] },
  maintenance: { title: 'Maintenance', endpoint: '/api/maintenance-orders', canCreate: ['ADMIN', 'MAINTENANCE', 'QUALITY', 'PRODUCTION_MANAGER', 'OPERATOR'],
    columns: [date('createdAt', 'Date'), { key: 'machineId', label: 'Machine', ref: { endpoint: '/api/machines', label: 'name' } }, { key: 'title', label: 'Titre' }, { key: 'priority', label: 'Priorité' }, status('status'), { key: 'requestedBy', label: 'Demandeur' }],
    fields: [{ key: 'machineId', label: 'Machine', type: 'ref', refEndpoint: '/api/machines', refLabel: 'name', required: true }, { key: 'title', label: 'Titre', required: true }, { key: 'description', label: 'Description' }, { key: 'priority', label: 'Priorité', type: 'select', options: ['LOW', 'MEDIUM', 'HIGH'], required: true }],
    actions: [{ label: 'En cours', method: 'POST', url: '/api/maintenance-orders/{id}/status', body: { status: 'IN_PROGRESS' }, roles: ['ADMIN', 'MAINTENANCE'], when: { status: 'OPEN' } },
              { label: 'Terminer', method: 'POST', url: '/api/maintenance-orders/{id}/status', body: { status: 'DONE' }, roles: ['ADMIN', 'MAINTENANCE'], when: { status: ['OPEN', 'IN_PROGRESS'] } }] },
  incidents: { title: 'Incidents de production', endpoint: '/api/incidents', canCreate: [],
    columns: [date('createdAt', 'Date'), { key: 'productionOrderId', label: 'OF (id)' }, { key: 'severity', label: 'Gravité', badge: true }, { key: 'description', label: 'Description' }, { key: 'reportedBy', label: 'Déclaré par' }] },
};

const listRoute = (path: string, key: string, roles: string[]) => ({
  path, component: ListPage, data: { config: LISTS[key] }, canActivate: [roleGuard(roles)],
});

/** Visitors who are not signed in only see the public pages. */
const anonymous: CanMatchFn = () => !inject(AuthService).loggedIn;

export const routes: Routes = [
  { path: '', pathMatch: 'full', canMatch: [anonymous], component: LandingPage },
  { path: 'inscription', canMatch: [anonymous], component: SignupPage },
  { path: 'no-access', component: NoAccessPage },
  { path: '', component: DashboardPage, canActivate: [customerHome, roleGuard(EMP)] },
  { path: 'shop', loadComponent: () => import('./pages/shop.page').then(m => m.ShopPage), canActivate: [roleGuard(['CUSTOMER', 'ADMIN'])] },
  { path: 'my-orders', loadComponent: () => import('./pages/my-orders.page').then(m => m.MyOrdersPage), canActivate: [roleGuard(['CUSTOMER', 'ADMIN'])] },
  listRoute('customers', 'customers', ['ADMIN', 'MANAGER', 'SALES', 'PRODUCTION_MANAGER']),
  listRoute('products', 'products', EMP),
  listRoute('variants', 'variants', EMP),
  listRoute('artworks', 'artworks', ['ADMIN', 'MANAGER', 'SALES']),
  listRoute('quotes', 'quotes', ['ADMIN', 'MANAGER', 'SALES']),
  { path: 'orders', component: ListPage, data: { config: LISTS['orders'], newLink: '/orders/new' }, canActivate: [roleGuard(['ADMIN', 'MANAGER', 'SALES', 'PRODUCTION_MANAGER', 'OPERATOR', 'QUALITY'])] },
  { path: 'orders/new', loadComponent: () => import('./pages/order-new.page').then(m => m.OrderNewPage), canActivate: [roleGuard(['ADMIN', 'SALES'])] },
  { path: 'orders/:id', loadComponent: () => import('./pages/order-detail.page').then(m => m.OrderDetailPage), canActivate: [roleGuard(['ADMIN', 'MANAGER', 'SALES', 'PRODUCTION_MANAGER', 'OPERATOR', 'QUALITY'])] },
  listRoute('production', 'production', ['ADMIN', 'MANAGER', 'PRODUCTION_MANAGER', 'OPERATOR', 'WAREHOUSE', 'QUALITY', 'SALES']),
  { path: 'production/:id', loadComponent: () => import('./pages/production-detail.page').then(m => m.ProductionDetailPage), canActivate: [roleGuard(['ADMIN', 'MANAGER', 'PRODUCTION_MANAGER', 'OPERATOR', 'WAREHOUSE', 'QUALITY', 'SALES'])] },
  { path: 'wall', loadComponent: () => import('./pages/wall.page').then(m => m.WallPage), canActivate: [roleGuard(['ADMIN', 'MANAGER', 'PRODUCTION_MANAGER', 'OPERATOR', 'QUALITY', 'MAINTENANCE'])] },
  { path: 'profile', loadComponent: () => import('./pages/profile.page').then(m => m.ProfilePage), canActivate: [roleGuard([...EMP, 'CUSTOMER'])] },
  { path: 'my-tasks', loadComponent: () => import('./pages/my-tasks.page').then(m => m.MyTasksPage), canActivate: [roleGuard(['OPERATOR', 'PRODUCTION_MANAGER', 'ADMIN'])] },
  listRoute('workstations', 'workstations', ['ADMIN', 'PRODUCTION_MANAGER', 'OPERATOR', 'MANAGER', 'MAINTENANCE', 'QUALITY', 'WAREHOUSE', 'SALES']),
  listRoute('incidents', 'incidents', ['ADMIN', 'MANAGER', 'PRODUCTION_MANAGER', 'OPERATOR', 'QUALITY']),
  listRoute('stocks', 'stocks', ['ADMIN', 'MANAGER', 'PRODUCTION_MANAGER', 'WAREHOUSE', 'QUALITY']),
  listRoute('materials', 'materials', ['ADMIN', 'MANAGER', 'PRODUCTION_MANAGER', 'WAREHOUSE', 'QUALITY']),
  listRoute('movements', 'movements', ['ADMIN', 'MANAGER', 'PRODUCTION_MANAGER', 'WAREHOUSE', 'QUALITY']),
  listRoute('machines', 'machines', ['ADMIN', 'MANAGER', 'PRODUCTION_MANAGER', 'OPERATOR', 'QUALITY', 'MAINTENANCE']),
  listRoute('telemetry', 'telemetry', ['ADMIN', 'MANAGER', 'PRODUCTION_MANAGER', 'OPERATOR', 'QUALITY', 'MAINTENANCE']),
  listRoute('events', 'events', ['ADMIN', 'MANAGER', 'PRODUCTION_MANAGER', 'OPERATOR', 'QUALITY', 'MAINTENANCE']),
  listRoute('inspections', 'inspections', ['ADMIN', 'MANAGER', 'PRODUCTION_MANAGER', 'OPERATOR', 'QUALITY', 'MAINTENANCE']),
  { path: 'quality/new', loadComponent: () => import('./pages/inspection-new.page').then(m => m.InspectionNewPage), canActivate: [roleGuard(['ADMIN', 'QUALITY'])] },
  listRoute('maintenance', 'maintenance', ['ADMIN', 'MANAGER', 'PRODUCTION_MANAGER', 'OPERATOR', 'QUALITY', 'MAINTENANCE']),
  { path: 'payments', loadComponent: () => import('./pages/payments.page').then(m => m.PaymentsPage), canActivate: [roleGuard(['ADMIN', 'MANAGER', 'SALES'])] },
  { path: 'twin', loadComponent: () => import('./pages/twin.page').then(m => m.TwinPage), canActivate: [roleGuard(['ADMIN', 'MANAGER', 'PRODUCTION_MANAGER', 'OPERATOR', 'QUALITY', 'MAINTENANCE'])] },
  { path: 'notifications', loadComponent: () => import('./modules/notifications').then(m => m.NotificationsPage), canActivate: [roleGuard(EMP)] },
  { path: 'messages', loadComponent: () => import('./modules/messages.page').then(m => m.MessagesPage), canActivate: [roleGuard(EMP)] },
  { path: 'agile', loadComponent: () => import('./modules/agile.page').then(m => m.AgilePage), canActivate: [roleGuard(EMP)] },
  { path: 'planning', loadComponent: () => import('./modules/planning.page').then(m => m.PlanningPage), canActivate: [roleGuard(EMP)] },
  { path: 'users', loadComponent: () => import('./pages/users.page').then(m => m.UsersPage), canActivate: [roleGuard(['ADMIN'])] },
  { path: 'assistant-settings', loadComponent: () => import('./pages/assistant-settings.page').then(m => m.AssistantSettingsPage), canActivate: [roleGuard(['ADMIN'])] },
  { path: '**', redirectTo: '' },
];

export const NAV: { path: string; label: string; roles: string[] }[] = [
  { path: '/shop', label: 'Boutique', roles: ['CUSTOMER', 'ADMIN'] },
  { path: '/my-orders', label: 'Mes commandes', roles: ['CUSTOMER', 'ADMIN'] },
  { path: '/', label: 'Tableau de bord', roles: EMP },
  { path: '/customers', label: 'Clients', roles: ['ADMIN', 'MANAGER', 'SALES', 'PRODUCTION_MANAGER'] },
  { path: '/products', label: 'Catalogue', roles: ['ADMIN', 'MANAGER', 'SALES'] },
  { path: '/artworks', label: 'Visuels', roles: ['ADMIN', 'MANAGER', 'SALES'] },
  { path: '/quotes', label: 'Devis', roles: ['ADMIN', 'MANAGER', 'SALES'] },
  { path: '/orders', label: 'Commandes', roles: ['ADMIN', 'MANAGER', 'SALES', 'PRODUCTION_MANAGER', 'OPERATOR', 'QUALITY'] },
  { path: '/production', label: 'Production', roles: ['ADMIN', 'MANAGER', 'PRODUCTION_MANAGER', 'OPERATOR', 'WAREHOUSE', 'QUALITY'] },
  { path: '/my-tasks', label: 'Mes tâches', roles: ['OPERATOR'] },
  { path: '/stocks', label: 'Stocks', roles: ['ADMIN', 'MANAGER', 'PRODUCTION_MANAGER', 'WAREHOUSE', 'QUALITY'] },
  { path: '/movements', label: 'Mouvements', roles: ['ADMIN', 'MANAGER', 'WAREHOUSE'] },
  { path: '/wall', label: 'Atelier live', roles: ['ADMIN', 'MANAGER', 'PRODUCTION_MANAGER', 'OPERATOR', 'QUALITY', 'MAINTENANCE'] },
  { path: '/twin', label: 'Jumeau numérique', roles: ['ADMIN', 'MANAGER', 'PRODUCTION_MANAGER', 'OPERATOR', 'QUALITY', 'MAINTENANCE'] },
  { path: '/machines', label: 'Machines', roles: ['ADMIN', 'MANAGER', 'PRODUCTION_MANAGER', 'OPERATOR', 'QUALITY', 'MAINTENANCE'] },
  { path: '/telemetry', label: 'Télémétrie', roles: ['ADMIN', 'MANAGER', 'MAINTENANCE', 'PRODUCTION_MANAGER'] },
  { path: '/inspections', label: 'Qualité', roles: ['ADMIN', 'MANAGER', 'QUALITY', 'PRODUCTION_MANAGER'] },
  { path: '/maintenance', label: 'Maintenance', roles: ['ADMIN', 'MANAGER', 'MAINTENANCE', 'QUALITY', 'PRODUCTION_MANAGER', 'OPERATOR'] },
  { path: '/messages', label: 'Messagerie', roles: EMP },
  { path: '/agile', label: 'Agile', roles: EMP },
  { path: '/planning', label: 'Planning', roles: EMP },
  { path: '/notifications', label: 'Notifications', roles: EMP },
  { path: '/payments', label: 'Paiements', roles: ['ADMIN', 'MANAGER', 'SALES'] },
  { path: '/users', label: 'Utilisateurs', roles: ['ADMIN'] },
  { path: '/assistant-settings', label: 'Assistant IA', roles: ['ADMIN'] },
  { path: '/incidents', label: 'Incidents', roles: ['ADMIN', 'MANAGER', 'PRODUCTION_MANAGER', 'OPERATOR', 'QUALITY'] },
];
