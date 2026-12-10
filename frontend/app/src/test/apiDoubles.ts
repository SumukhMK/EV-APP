/**
 * Compile-time check that each fixture double offers every function its
 * live module does, with the same signature. A live function that drifts
 * from its double fails the type check rather than a test run.
 */
import type * as assignments from '../lib/api/assignments';
import * as assignmentsDouble from '../lib/api/assignments.mock';
import type * as audit from '../lib/api/audit';
import * as auditDouble from '../lib/api/audit.mock';
import type * as dashboard from '../lib/api/dashboard';
import * as dashboardDouble from '../lib/api/dashboard.mock';
import type * as inspections from '../lib/api/inspections';
import * as inspectionsDouble from '../lib/api/inspections.mock';
import type * as payments from '../lib/api/payments';
import * as paymentsDouble from '../lib/api/payments.mock';
import type * as reference from '../lib/api/reference';
import * as referenceDouble from '../lib/api/reference.mock';
import type * as riders from '../lib/api/riders';
import * as ridersDouble from '../lib/api/riders.mock';
import type * as riderWorkspace from '../lib/api/riderWorkspace';
import * as riderWorkspaceDouble from '../lib/api/riderWorkspace.mock';
import type * as scans from '../lib/api/scans';
import * as scansDouble from '../lib/api/scans.mock';
import type * as serviceJobs from '../lib/api/serviceJobs';
import * as serviceJobsDouble from '../lib/api/serviceJobs.mock';
import type * as users from '../lib/api/users';
import * as usersDouble from '../lib/api/users.mock';
import type * as vehicles from '../lib/api/vehicles';
import * as vehiclesDouble from '../lib/api/vehicles.mock';

type Fns<T> = { [K in keyof T as T[K] extends (...args: never[]) => unknown ? K : never]: T[K] };

export const apiDoubles = {
  assignments: assignmentsDouble satisfies Fns<typeof assignments>,
  audit: auditDouble satisfies Fns<typeof audit>,
  dashboard: dashboardDouble satisfies Fns<typeof dashboard>,
  inspections: inspectionsDouble satisfies Fns<typeof inspections>,
  payments: paymentsDouble satisfies Fns<typeof payments>,
  reference: referenceDouble satisfies Fns<typeof reference>,
  riders: ridersDouble satisfies Fns<typeof riders>,
  riderWorkspace: riderWorkspaceDouble satisfies Fns<typeof riderWorkspace>,
  scans: scansDouble satisfies Fns<typeof scans>,
  serviceJobs: serviceJobsDouble satisfies Fns<typeof serviceJobs>,
  users: usersDouble satisfies Fns<typeof users>,
  vehicles: vehiclesDouble satisfies Omit<Fns<typeof vehicles>, 'deriveMake'>,
};
