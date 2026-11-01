import type { ReviewValues } from '../../api/reviews';

export const reviewDimensions = [
  ['explanations', 'Explicaciones'],
  ['workload', 'Exigencia'],
  ['material', 'Material'],
  ['organization', 'Organización'],
] as const;

export function readReviewValues(form: FormData, comment: string): ReviewValues {
  const optionalRating = (key: string) => form.get(key) ? Number(form.get(key)) : null;
  return {
    rating: Number(form.get('rating')),
    explanations: optionalRating('explanations'),
    workload: optionalRating('workload'),
    material: optionalRating('material'),
    organization: optionalRating('organization'),
    comment: comment.trim(),
  };
}
