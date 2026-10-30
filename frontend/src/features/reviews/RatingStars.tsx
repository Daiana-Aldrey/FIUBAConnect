export default function RatingStars({ value }: { value: number }) {
  return <span className="reviews-stars" role="img" aria-label={`${value.toLocaleString('es-AR', { maximumFractionDigits: 1 })} de 5 estrellas`}>
    {[0, 1, 2, 3, 4].map(index => <span className="reviews-star" aria-hidden="true" key={index}>★<span style={{ width: `${Math.max(0, Math.min(1, value - index)) * 100}%` }}>★</span></span>)}
  </span>;
}
