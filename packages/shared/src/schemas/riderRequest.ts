import { z } from 'zod';

/** Mirrors the existing rider service endpoint; the server validates again. */
export const riderRequestSchema = z.object({
  type: z.enum(['SERVICE', 'RSA']),
  damage: z.enum(['NONE', 'MINOR', 'MAJOR', 'ACCIDENT']),
  issue: z.string().trim().min(1, 'Describe the issue').max(2000, 'Use 2,000 characters or fewer'),
  location: z.string().trim().max(100, 'Use 100 characters or fewer'),
}).superRefine((value, context) => {
  if (value.type === 'RSA' && !value.location) {
    context.addIssue({ code: 'custom', path: ['location'], message: 'Enter your location for roadside assistance' });
  }
});
export type RiderRequestValues = z.infer<typeof riderRequestSchema>;
