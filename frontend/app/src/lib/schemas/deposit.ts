import { z } from 'zod';

export const depositTopUpSchema = z.object({
  amount: z.string().trim()
    .regex(/^\d{1,13}$/, 'Enter an amount in whole rupees')
    .refine((value) => Number(value) > 0, 'Enter a top-up greater than zero'),
});
