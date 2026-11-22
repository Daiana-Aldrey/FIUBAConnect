import { HomeIcon } from '../../components/Icons';
import RatingStars from './RatingStars';
import { sectionTitle } from './professorSurname';
import { periodLabel, type ReviewSchedule, type ReviewSection } from './types';

interface SectionCarouselProps {
  sections: ReviewSection[];
  selectedId: string;
  disabled?: boolean;
  onSelect: (sectionId: string) => void;
}

const DAY_LABELS: Record<string, string> = {
  LUN: 'Lunes', MONDAY: 'Lunes', LUNES: 'Lunes',
  MAR: 'Martes', TUESDAY: 'Martes', MARTES: 'Martes',
  MIE: 'Miércoles', MIÉ: 'Miércoles', WEDNESDAY: 'Miércoles', MIERCOLES: 'Miércoles',
  JUE: 'Jueves', THURSDAY: 'Jueves', JUEVES: 'Jueves',
  VIE: 'Viernes', FRIDAY: 'Viernes', VIERNES: 'Viernes',
  SAB: 'Sábado', SÁBADO: 'Sábado', SATURDAY: 'Sábado', SABADO: 'Sábado',
  DOM: 'Domingo', SUNDAY: 'Domingo', DOMINGO: 'Domingo',
};

function toMinutes(time: string): number {
  const [h, m] = time.slice(0, 5).split(':').map(Number);
  return (Number.isFinite(h) ? h : 0) * 60 + (Number.isFinite(m) ? m : 0);
}

function formatHour(minutes: number): string {
  const h = Math.floor(minutes / 60);
  const m = minutes % 60;
  return m === 0 ? String(h) : `${h}:${String(m).padStart(2, '0')}`;
}

function joinList(items: string[]): string {
  if (items.length <= 1) return items[0] ?? '';
  if (items.length === 2) return `${items[0]} y ${items[1]}`;
  return `${items.slice(0, -1).join(', ')} y ${items[items.length - 1]}`;
}

/** Resume los horarios de cursada en un texto compacto (ej: "Martes y Jueves 14 a 18"). */
function formatCarouselSchedule(schedules: ReviewSchedule[] | undefined): string {
  if (!schedules || schedules.length === 0) {
    return 'Horarios sin información registrada';
  }

  // Agrupar por día y fusionar bloques contiguos o solapados (ej. teórica + práctica).
  const rangesByDay = new Map<string, { start: number; end: number }[]>();
  for (const item of schedules) {
    const dayName = DAY_LABELS[item.day.trim().toUpperCase()] ?? item.day;
    const start = toMinutes(item.start);
    const end = toMinutes(item.end);
    const list = rangesByDay.get(dayName) ?? [];
    list.push({ start, end });
    rangesByDay.set(dayName, list);
  }

  const dayEntries: { day: string; range: string }[] = [];
  for (const [day, raw] of rangesByDay) {
    const sorted = [...raw].sort((a, b) => a.start - b.start || a.end - b.end);
    const merged: { start: number; end: number }[] = [];
    for (const slot of sorted) {
      const prev = merged[merged.length - 1];
      if (prev && prev.end >= slot.start) {
        prev.end = Math.max(prev.end, slot.end);
      } else {
        merged.push({ ...slot });
      }
    }
    const rangeText = merged.map(slot => `${formatHour(slot.start)} a ${formatHour(slot.end)}`).join(', ');
    dayEntries.push({ day, range: rangeText });
  }

  // Agrupar días que comparten el mismo horario (ej. "Martes y Jueves 14 a 18").
  const daysByRange = new Map<string, string[]>();
  for (const entry of dayEntries) {
    const list = daysByRange.get(entry.range) ?? [];
    list.push(entry.day);
    daysByRange.set(entry.range, list);
  }

  return [...daysByRange.entries()]
    .map(([range, days]) => `${joinList(days)} ${range}`)
    .join(' · ');
}

/**
 * Carrusel de cátedras/comisiones ordenadas de mayor a menor rating.
 * Muestra la cátedra activa en una tarjeta uniforme y permite recorrer el resto con flechas.
 */
export default function SectionCarousel({
  sections,
  selectedId,
  disabled = false,
  onSelect,
}: SectionCarouselProps) {
  if (sections.length === 0) return null;

  const currentIndex = Math.max(
    0,
    sections.findIndex(section => String(section.id) === selectedId),
  );
  const current = sections[currentIndex];
  const hasMultiple = sections.length > 1;
  const maxReviewCount = Math.max(0, ...sections.map(section => section.reviewCount));
  const isTopRated = currentIndex === 0 && current.reviewCount > 0 && current.rating != null;
  const isMostReviewed =
    hasMultiple &&
    current.reviewCount > 0 &&
    current.reviewCount === maxReviewCount &&
    sections.some(section => section.reviewCount < maxReviewCount);
  const formattedRating = current.rating != null
    ? current.rating.toLocaleString('es-AR', { maximumFractionDigits: 1 })
    : null;
  const cardTitle = sectionTitle(current.code, current.professors);
  const scheduleText = formatCarouselSchedule(current.schedules);

  function goTo(index: number) {
    if (disabled || sections.length === 0) return;
    const wrapped = ((index % sections.length) + sections.length) % sections.length;
    onSelect(String(sections[wrapped].id));
  }

  return (
    <section
      className="reviews-carousel"
      aria-label="Cátedras y comisiones"
      onKeyDown={event => {
        if (!hasMultiple) return;
        if (event.key === 'ArrowLeft') {
          event.preventDefault();
          goTo(currentIndex - 1);
        } else if (event.key === 'ArrowRight') {
          event.preventDefault();
          goTo(currentIndex + 1);
        }
      }}
    >
      <div className="reviews-carousel__header">
        <div className="reviews-carousel__title-group">
          <span className="reviews-carousel__label">Cátedra / comisión</span>
          {hasMultiple && (
            <span className="reviews-carousel__order-hint">Ordenadas por mayor rating</span>
          )}
        </div>
        {hasMultiple && (
          <span className="reviews-carousel__counter" aria-live="polite">
            {currentIndex + 1} de {sections.length}
          </span>
        )}
      </div>

      <div className="reviews-carousel__stage">
        {hasMultiple && (
          <button
            type="button"
            className="reviews-carousel__arrow"
            aria-label="Cátedra anterior"
            disabled={disabled}
            onClick={() => goTo(currentIndex - 1)}
          >
            <HomeIcon name="chevron-left" size={20} />
          </button>
        )}

        <article className="reviews-carousel__card" aria-live="polite">
          <div className="reviews-carousel__card-main">
            <div className="reviews-carousel__badges">
              {isTopRated && (
                <span className="reviews-carousel__badge reviews-carousel__badge--top">
                  ★ Mejor valorada
                </span>
              )}
              {isMostReviewed && (
                <span className="reviews-carousel__badge reviews-carousel__badge--popular">
                  Con más reviews
                </span>
              )}
              <span className="reviews-carousel__badge">
                Última oferta · {periodLabel(current.period)}
              </span>
            </div>

            <h2 className="reviews-carousel__code" title={cardTitle}>
              {cardTitle}
            </h2>
            <p className="reviews-carousel__schedule" title={scheduleText}>
              <HomeIcon name="clock" size={14} />
              <span>{scheduleText}</span>
            </p>
          </div>

          <div className="reviews-carousel__rating-box">
            {current.reviewCount > 0 && formattedRating !== null && current.rating != null ? (
              <>
                <div className="reviews-carousel__score-row">
                  <strong className="reviews-carousel__score">{formattedRating}</strong>
                  <RatingStars value={current.rating} />
                </div>
                <span className="reviews-carousel__review-count">
                  {current.reviewCount} {current.reviewCount === 1 ? 'review' : 'reviews'}
                </span>
              </>
            ) : (
              <>
                <div className="reviews-carousel__score-row">
                  <span className="reviews-carousel__score-empty">—</span>
                  <RatingStars value={0} />
                </div>
                <span className="reviews-carousel__review-count">Sin reviews</span>
              </>
            )}
          </div>
        </article>

        {hasMultiple && (
          <button
            type="button"
            className="reviews-carousel__arrow"
            aria-label="Siguiente cátedra"
            disabled={disabled}
            onClick={() => goTo(currentIndex + 1)}
          >
            <HomeIcon name="chevron" size={20} />
          </button>
        )}
      </div>

      {hasMultiple && (
        <div className="reviews-carousel__dots" role="tablist" aria-label="Posición en el carrusel de cátedras">
          {sections.map((section, index) => {
            const active = index === currentIndex;
            const ratingText = section.rating != null
              ? `, rating ${section.rating.toLocaleString('es-AR', { maximumFractionDigits: 1 })}`
              : ', sin reviews';
            return (
              <button
                key={section.id}
                type="button"
                role="tab"
                aria-selected={active}
                aria-label={`${sectionTitle(section.code, section.professors)}${ratingText}`}
                className={`reviews-carousel__dot${active ? ' reviews-carousel__dot--active' : ''}`}
                disabled={disabled}
                onClick={() => goTo(index)}
              />
            );
          })}
        </div>
      )}
    </section>
  );
}
