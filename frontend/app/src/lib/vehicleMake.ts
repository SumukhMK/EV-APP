/**
 * The make shown beside a model in the vehicle list. The fleet runs two
 * makers today and their model names don't overlap, so the name decides.
 */
/** Derive the make from the model name. */
export function deriveMake(model: string): string {
  return model.startsWith('Eagle') ? 'e-Connects' : 'e-Sprinto';
}
