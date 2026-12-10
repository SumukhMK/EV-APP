// oxlint-disable react/only-export-components -- Every route below is a `lazy()`
// wrapper, which reads as a component declaration to the fast-refresh rule. The
// module exports one thing, `router`, and is never itself hot-reloaded as a
// component; splitting twenty-six one-line wrappers into their own files to
// satisfy the heuristic would make the route table unreadable for no gain.
import { lazy } from 'react';
import { createBrowserRouter, Navigate, useParams } from 'react-router-dom';
import { AppLayout } from '../layouts/AppLayout';
import { navForRole } from './nav';
import { useSession } from './sessionContext';
import { RequireSession } from './RequireSession';
import { RouteFallback } from '../components/RouteFallback';
import { RouteError } from '../components/RouteError';
import { Login } from '../pages/Login';

/**
 * Every artboard in the signed-off wireframe has a route. The ones that are
 * Every screen in the product is built; the Placeholder that used to stand
 * can walk the whole rail without hitting a dead link — and so it stays
 * obvious what is left.
 *
 * **Every screen behind the shell is code-split.** One bundle shipped all
 * twenty-six screens to a fleet operator who opens three of them; now the
 * first paint carries the shell and nothing else, and a screen arrives when it
 * is asked for. `AppLayout` holds the single Suspense boundary — the rail and
 * the mode toggle never unmount, so a navigation swaps the column rather than
 * blanking the page. See `npm run size` for the budget this buys.
 *
 * `Login` is deliberately *not* split. Splitting it was tried and measured: it
 * saved 3KB gzipped, because the shell already pulls MUI's input stack through
 * the rail and the mode toggle, and it bought that with a spinner on the one
 * screen where there is nothing else on the page to look at.
 *
 * The pages export named components, so each import is mapped to a default —
 * that is the whole reason for the `.then()` on every line below.
 */
const RiderWorkspace = lazy(() => import('../pages/rider/RiderWorkspace'));
const Dashboard = lazy(() => import('../pages/Dashboard').then((m) => ({ default: m.Dashboard })));
const TodayOperations = lazy(() =>
  import('../pages/operations/TodayOperations').then((m) => ({ default: m.TodayOperations })),
);

// Fleet — SMK
const VehiclesList = lazy(() => import('../pages/vehicles/VehiclesList').then((m) => ({ default: m.VehiclesList })));
const AddVehicle = lazy(() => import('../pages/vehicles/AddVehicle').then((m) => ({ default: m.AddVehicle })));
const EditVehicle = lazy(() => import('../pages/vehicles/EditVehicle').then((m) => ({ default: m.EditVehicle })));
const BulkUploadVehicles = lazy(() =>
  import('../pages/vehicles/BulkUploadVehicles').then((m) => ({ default: m.BulkUploadVehicles })),
);
const VehicleDetail = lazy(() => import('../pages/vehicles/VehicleDetail').then((m) => ({ default: m.VehicleDetail })));
const Inspection = lazy(() => import('../pages/service/Inspection').then((m) => ({ default: m.Inspection })));
const ServiceManagement = lazy(() =>
  import('../pages/service/ServiceManagement').then((m) => ({ default: m.ServiceManagement })),
);
const LegacyJobList = lazy(() =>
  import('../pages/service/LegacyJobList').then((m) => ({ default: m.LegacyJobList })),
);
const AssistanceJob = lazy(() =>
  import('../pages/service/AssistanceJob').then((m) => ({ default: m.AssistanceJob })),
);

// Riders — Abhiram
const RidersList = lazy(() => import('../pages/riders/RidersList').then((m) => ({ default: m.RidersList })));
const OnboardRider = lazy(() => import('../pages/riders/OnboardRider').then((m) => ({ default: m.OnboardRider })));
const RiderDetail = lazy(() => import('../pages/riders/RiderDetail').then((m) => ({ default: m.RiderDetail })));
const AssignVehicle = lazy(() =>
  import('../pages/assignments/AssignVehicle').then((m) => ({ default: m.AssignVehicle })),
);
const ExchangeVehicle = lazy(() =>
  import('../pages/assignments/ExchangeVehicle').then((m) => ({ default: m.ExchangeVehicle })),
);
const DeboardRider = lazy(() =>
  import('../pages/assignments/DeboardRider').then((m) => ({ default: m.DeboardRider })),
);

// Money — SMK
/** An old receipt link lands on that rider's account. */
function RiderReceiptRedirect() {
  const { riderId = '' } = useParams();
  return <Navigate to={`/payments/riders/${riderId}`} replace />;
}

const Collections = lazy(() => import('../pages/payments/Collections').then((m) => ({ default: m.Collections })));
const RiderAccount = lazy(() => import('../pages/payments/RiderAccount').then((m) => ({ default: m.RiderAccount })));
const TodayCollections = lazy(() =>
  import('../pages/payments/TodayCollections').then((m) => ({ default: m.TodayCollections })),
);

// Admin — SMK
const Users = lazy(() => import('../pages/users/Users').then((m) => ({ default: m.Users })));
const AuditLog = lazy(() => import('../pages/admin/AuditLog').then((m) => ({ default: m.AuditLog })));
const Flows = lazy(() => import('../pages/admin/Flows').then((m) => ({ default: m.Flows })));
const DesignTokens = lazy(() => import('../pages/admin/DesignTokens').then((m) => ({ default: m.DesignTokens })));

function Landing() {
  const { user } = useSession();
  return <Navigate to={user.roleKey === 'RIDER' ? '/rider/home' : '/dashboard'} replace />;
}

function LoginRoute() {
  const { signedIn, restoring } = useSession();
  if (restoring) return <RouteFallback />;
  return signedIn ? <Landing /> : <Login />;
}

export const router = createBrowserRouter([
  { path: '/login', element: <LoginRoute />, errorElement: <RouteError /> },
  {
    element: (
      <RequireSession>
        <AppLayout />
      </RequireSession>
    ),
    // One boundary for the whole shell: a screen that throws — or a chunk that
    // 404s after a deploy — loses the content column, not the application.
    errorElement: <RouteError />,
    children: [
      { index: true, element: <Landing /> },
      ...navForRole('RIDER').flatMap(({ items }) =>
        items.map(({ path }) => ({ path, element: <RiderWorkspace section={path.split('/')[2]} /> })),
      ),
      { path: '/dashboard', element: <Dashboard /> },

      // Operations — SMK
      { path: '/operations/today', element: <TodayOperations /> },

      // Fleet — SMK
      { path: '/vehicles', element: <VehiclesList /> },
      { path: '/vehicles/new', element: <AddVehicle /> },
      { path: '/vehicles/bulk-upload', element: <BulkUploadVehicles /> },
      { path: '/vehicles/:vehicleId', element: <VehicleDetail /> },
      { path: '/vehicles/:vehicleId/edit', element: <EditVehicle /> },

      // Service management — SMK
      { path: '/service/queues', element: <ServiceManagement /> },
      // The old QC queue and Help desk lists now open Job cards with the same filter.
      { path: '/service/qc', element: <LegacyJobList /> },
      { path: '/service/inspection', element: <Inspection /> },
      { path: '/service/assistance', element: <LegacyJobList /> },
      // A job card is opened from one of the two boards now, not from a page of its own.
      { path: '/service/assistance/new', element: <Navigate to="/service/queues" replace /> },
      { path: '/service/assistance/:jobId', element: <AssistanceJob /> },
      // Legacy paths from before Service management had its own section.
      { path: '/inspections', element: <Navigate to="/service/inspection" replace /> },
      { path: '/qc', element: <Navigate to="/service/qc" replace /> },
      { path: '/service', element: <Navigate to="/service/queues" replace /> },

      // Riders — Abhiram
      { path: '/riders', element: <RidersList /> },
      { path: '/riders/onboard', element: <OnboardRider /> },
      { path: '/riders/:riderId', element: <RiderDetail /> },
      { path: '/assignments/assign', element: <AssignVehicle /> },
      { path: '/assignments/exchange', element: <ExchangeVehicle /> },
      { path: '/assignments/deboard', element: <DeboardRider /> },

      // Money — SMK
      { path: '/payments/collections', element: <Collections /> },
      { path: '/payments/riders/:riderId', element: <RiderAccount /> },
      { path: '/payments/today', element: <TodayCollections /> },
      // The weekly run and the overdue list became Collections and its Late filter.
      { path: '/payments/run', element: <Navigate to="/payments/collections" replace /> },
      { path: '/payments/run/:riderId', element: <RiderReceiptRedirect /> },
      { path: '/payments/overdue', element: <Navigate to="/payments/collections?filter=owes" replace /> },
      // Recovery was a page of links to these lists; the filtered Vehicles list is the screen.
      { path: '/recovery', element: <Navigate to="/vehicles?state=RECOVERY" replace /> },

      // Admin — SMK
      { path: '/users', element: <Users /> },
      { path: '/audit', element: <AuditLog /> },
      { path: '/design-tokens', element: <DesignTokens /> },
      { path: '/flows', element: <Flows /> },

      { path: '*', element: <Landing /> },
    ],
  },
]);
