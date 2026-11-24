import { useEffect, useState, type CSSProperties, type ReactNode } from "react"
import { DAYS_LIST, HOURS_OPTIONS, MAX_TARGET_SUBJECTS } from "./constants"
import type { RestrictionsDrawerProps, SubjectMode } from "./types"

const SUBJECT_MODE_OPTIONS: { mode: SubjectMode; label: string }[] = [
  { mode: "optional", label: "Opcional" },
  { mode: "required", label: "Obligatoria" },
  { mode: "excluded", label: "Excluir" },
]

function DrawerButton({
  children,
  secondary,
  onClick,
  style,
}: {
  children: ReactNode
  secondary?: boolean
  onClick?: () => void
  style?: CSSProperties
}) {
  return (
    <button
      type="button"
      className={`button ${secondary ? "button-secondary" : ""}`}
      onClick={onClick}
      style={style}
    >
      {children}
    </button>
  )
}

export default function RestrictionsDrawer({
  open,
  targetSubjectsCount,
  setTargetSubjectsCount,
  preferredCommissions,
  setPreferredCommissions,
  subjectModes,
  setSubjectModes,
  selectedSubjectConfig,
  setSelectedSubjectConfig,
  subjectGroups,
  preferredCampus: _preferredCampus,
  setPreferredCampus: _setPreferredCampus,
  blockedDays,
  setBlockedDays,
  timeRestrictions,
  setTimeRestrictions,
  selectedDayConfig,
  setSelectedDayConfig,
  newFrom,
  setNewFrom,
  newTo,
  setNewTo,
  restrictionError,
  setRestrictionError,
  onAddTimeRestriction,
  onRemoveTimeRestriction,
  onApply,
  onClose,
}: RestrictionsDrawerProps) {
  const [subjectsExpanded, setSubjectsExpanded] = useState(false)

  useEffect(() => {
    if (!open) return
    const root = document.documentElement
    const previousOverflow = root.style.overflow
    root.style.overflow = "hidden"
    return () => {
      root.style.overflow = previousOverflow
    }
  }, [open])

  if (!open) return null

  const modeOf = (code: string): SubjectMode => subjectModes[code] ?? "optional"
  const requiredCount = subjectGroups.filter((group) => modeOf(group.subjectCode) === "required").length
  const excludedCount = subjectGroups.filter((group) => modeOf(group.subjectCode) === "excluded").length
  const optionalCount = subjectGroups.length - requiredCount - excludedCount
  const maxCount = Math.min(MAX_TARGET_SUBJECTS, subjectGroups.length - excludedCount)
  const freeSlots = Math.max(0, targetSubjectsCount - requiredCount)

  const setMode = (code: string, mode: SubjectMode) => {
    const next = { ...subjectModes }
    if (mode === "optional") delete next[code]
    else next[code] = mode
    setSubjectModes(next)
    setRestrictionError(null)
    const nextRequired = subjectGroups.filter((group) => (next[group.subjectCode] ?? "optional") === "required").length
    const nextExcluded = subjectGroups.filter((group) => next[group.subjectCode] === "excluded").length
    const nextMax = Math.min(MAX_TARGET_SUBJECTS, subjectGroups.length - nextExcluded)
    // La cantidad nunca queda por debajo de las obligatorias ni por encima de lo disponible
    setTargetSubjectsCount((current) => Math.min(nextMax, Math.max(current, nextRequired)))
  }

  const summary = targetSubjectsCount === 0
    ? "Elegí cuántas materias querés cursar."
    : requiredCount === 0
      ? `El planificador elige ${targetSubjectsCount} entre ${optionalCount} materias opcionales.`
      : freeSlots === 0
        ? `${requiredCount} ${requiredCount === 1 ? "materia fija" : "materias fijas"}, sin lugares libres.`
        : `${requiredCount} ${requiredCount === 1 ? "fija" : "fijas"} + ${freeSlots} a elegir entre ${optionalCount} opcionales.`

  return (
    <div className="drawer-overlay" onMouseDown={onClose}>
      <aside
        className="restrictions-drawer"
        onMouseDown={(event) => event.stopPropagation()}
      >
        <div className="form-error-slot" aria-live="polite" style={{ margin: '0 0 12px' }}>
          {restrictionError && (
            <p role="alert" className="inline-error-message">
              {restrictionError}
            </p>
          )}
        </div>

        <div>
          <div className="drawer-head">
            <div>
              <p className="eyebrow">PREFERENCIAS</p>
              <h2>Mis restricciones</h2>
            </div>
            <button type="button" onClick={onClose}>
              ✕
            </button>
          </div>
          <p className="drawer-intro">
            Configurá cuántas materias cursar, cuáles fijar o excluir y tus límites de horarios.
          </p>
        </div>

        <div className="drawer-body">
          <div className="restriction-group">
            <strong>Cantidad de materias a cursar</strong>
            <p>
              Definí cuántas materias querés incluir en tu plan para este cuatrimestre.
            </p>
            <div className="drawer-count-grid">
              {Array.from({ length: Math.max(1, maxCount) }, (_, index) => index + 1).map((count) => (
                <button
                  key={count}
                  type="button"
                  className={`choice-chip-btn ${targetSubjectsCount === count ? "active" : ""}`}
                  disabled={count < requiredCount || count > maxCount}
                  onClick={() => setTargetSubjectsCount(targetSubjectsCount === count && requiredCount === 0 ? 0 : count)}
                >
                  {count} {count === 1 ? "materia" : "materias"}
                </button>
              ))}
            </div>
          </div>

          <div className="restriction-group">
            <strong>Materias habilitadas</strong>
            <p>
              Marcá las que tenés que cursar sí o sí y las que no querés cursar. El resto de los
              lugares se completa con las opcionales que mejor encajen en tu horario.
            </p>
            <div className="drawer-subject-summary">
              <span aria-live="polite">{summary}</span>
              <button
                type="button"
                className="drawer-subject-expand"
                aria-expanded={subjectsExpanded}
                aria-controls="drawer-subject-list"
                onClick={() => setSubjectsExpanded((current) => !current)}
              >
                {subjectsExpanded ? "Ocultar materias" : `Elegir materias (${subjectGroups.length})`}
                <span className="drawer-subject-expand-caret" aria-hidden="true">▾</span>
              </button>
            </div>

            {!subjectsExpanded && requiredCount + excludedCount > 0 && (
              <ul className="drawer-subject-tags">
                {subjectGroups
                  .filter((group) => modeOf(group.subjectCode) !== "optional")
                  .map((group) => {
                    const mode = modeOf(group.subjectCode)
                    return (
                      <li key={group.subjectCode} className={`drawer-subject-tag ${mode}`}>
                        <span className="drawer-subject-tag-kind">{mode === "required" ? "Fija" : "Excluida"}</span>
                        {group.subjectName}
                        <button
                          type="button"
                          aria-label={`Volver ${group.subjectName} a opcional`}
                          onClick={() => setMode(group.subjectCode, "optional")}
                        >
                          ✕
                        </button>
                      </li>
                    )
                  })}
              </ul>
            )}

            <ul className="drawer-subject-list" id="drawer-subject-list" hidden={!subjectsExpanded}>
              {subjectGroups.map((group) => {
                const mode = modeOf(group.subjectCode)
                const commissionOpen = selectedSubjectConfig === group.subjectName
                const preferred = preferredCommissions[group.subjectName]
                return (
                  <li key={group.subjectCode} className={`drawer-subject-row mode-${mode}`}>
                    <div className="drawer-subject-row-main">
                      <div className="drawer-subject-info">
                        <strong>{group.subjectName}</strong>
                        <span>
                          {group.commissions.length} {group.commissions.length === 1 ? "comisión" : "comisiones"}
                          {preferred ? ` · Preferida: ${preferred}` : ""}
                        </span>
                      </div>
                      <div className="drawer-subject-controls">
                        <div className="drawer-mode-toggle" role="radiogroup" aria-label={`Estado de ${group.subjectName}`}>
                          {SUBJECT_MODE_OPTIONS.map((option) => (
                            <button
                              key={option.mode}
                              type="button"
                              role="radio"
                              aria-checked={mode === option.mode}
                              className={`drawer-mode-btn ${option.mode} ${mode === option.mode ? "active" : ""}`}
                              onClick={() => setMode(group.subjectCode, option.mode)}
                            >
                              {option.label}
                            </button>
                          ))}
                        </div>
                        <button
                          type="button"
                          className="drawer-commission-toggle"
                          aria-expanded={commissionOpen}
                          disabled={mode === "excluded"}
                          onClick={() => setSelectedSubjectConfig(commissionOpen ? null : group.subjectName)}
                        >
                          Comisión <span aria-hidden="true">▾</span>
                        </button>
                      </div>
                    </div>

                    {commissionOpen && mode !== "excluded" && (
                      <div className="drawer-radio-list drawer-subject-commissions">
                        <label className="drawer-radio-item">
                          <input
                            type="radio"
                            name={`comm-${group.subjectCode}`}
                            checked={!preferred}
                            onChange={() => {
                              const updated = { ...preferredCommissions }
                              delete updated[group.subjectName]
                              setPreferredCommissions(updated)
                            }}
                          />
                          <span>Cualquier comisión disponible (Recomendado)</span>
                        </label>
                        {group.commissions.map((commission) => (
                          <label key={commission.id} className="drawer-radio-item space-between">
                            <div className="drawer-radio-label">
                              <input
                                type="radio"
                                name={`comm-${group.subjectCode}`}
                                checked={preferred === commission.professor}
                                onChange={() => setPreferredCommissions({
                                  ...preferredCommissions,
                                  [group.subjectName]: commission.professor,
                                })}
                              />
                              <strong>{commission.professor} (Curso: {commission.sectionCode})</strong>
                            </div>
                            <span className="drawer-radio-schedule">{commission.scheduleSummary}</span>
                          </label>
                        ))}
                      </div>
                    )}
                  </li>
                )
              })}
            </ul>
          </div>

          <div className="restriction-group">
            <strong>Restricciones por día</strong>
            <p>
              Hacé clic en un día para definir sus horarios no disponibles.
            </p>
            <div className="drawer-days-grid">
              {DAYS_LIST.map((day) => {
                const isFullBlocked = blockedDays.includes(day)
                const dayRanges = timeRestrictions.filter((restriction) => restriction.day === day)
                const isSelected = selectedDayConfig === day
                const hasRestriction = isFullBlocked || dayRanges.length > 0
                return (
                  <button
                    key={day}
                    type="button"
                    className={`choice-chip-btn ${isSelected ? "active" : ""} ${hasRestriction ? "has-restriction" : ""}`}
                    onClick={() => {
                      setSelectedDayConfig(isSelected ? null : day)
                      setRestrictionError(null)
                    }}
                  >
                    <span>{day.slice(0, 3)}</span>
                    {isFullBlocked && <span className="day-tag blocked">Ocupado</span>}
                    {!isFullBlocked && dayRanges.length > 0 && (
                      <span className="day-tag ranges">
                        {dayRanges.length} {dayRanges.length === 1 ? "franja" : "franjas"}
                      </span>
                    )}
                  </button>
                )
              })}
            </div>

            {selectedDayConfig && (
              <div className="drawer-subpanel">
                <div className="drawer-subpanel-head">
                  <strong>Configuración de horarios para el {selectedDayConfig}</strong>
                  <button
                    type="button"
                    onClick={() => {
                      setSelectedDayConfig(null)
                      setRestrictionError(null)
                    }}
                  >
                    Cerrar
                  </button>
                </div>

                <label className="drawer-checkbox-label">
                  <input
                    type="checkbox"
                    checked={blockedDays.includes(selectedDayConfig)}
                    onChange={(event) => {
                      setRestrictionError(null)
                      if (event.target.checked) {
                        setBlockedDays([...blockedDays, selectedDayConfig])
                        setTimeRestrictions(timeRestrictions.filter((restriction) => restriction.day !== selectedDayConfig))
                      } else {
                        setBlockedDays(blockedDays.filter((day) => day !== selectedDayConfig))
                      }
                    }}
                  />
                  Bloquear este día completo
                </label>

                {!blockedDays.includes(selectedDayConfig) ? (
                  <div className="drawer-ranges-section">
                    <span className="drawer-ranges-hint">
                      O agregá franjas horarias no disponibles para cursar:
                    </span>

                    {timeRestrictions.filter((restriction) => restriction.day === selectedDayConfig).length > 0 && (
                      <div className="drawer-ranges-list">
                        {timeRestrictions.filter((restriction) => restriction.day === selectedDayConfig).map((restriction) => (
                          <div key={restriction.id} className="drawer-range-item">
                            <span><strong>{restriction.from} hs</strong> — <strong>{restriction.to} hs</strong></span>
                            <button type="button" onClick={() => onRemoveTimeRestriction(restriction.id)}>✕</button>
                          </div>
                        ))}
                      </div>
                    )}

                    <div className="drawer-range-inputs">
                      <div className="drawer-select-field">
                        <span>Desde</span>
                        <select value={newFrom} onChange={(event) => { setNewFrom(event.target.value); setRestrictionError(null) }}>
                          {HOURS_OPTIONS.map((hour) => <option key={hour} value={hour}>{hour}</option>)}
                        </select>
                      </div>
                      <div className="drawer-select-field">
                        <span>Hasta</span>
                        <select value={newTo} onChange={(event) => { setNewTo(event.target.value); setRestrictionError(null) }}>
                          {HOURS_OPTIONS.map((hour) => <option key={hour} value={hour}>{hour}</option>)}
                        </select>
                      </div>
                      <DrawerButton secondary onClick={() => onAddTimeRestriction(selectedDayConfig)}>
                        + Agregar franja
                      </DrawerButton>
                    </div>
                  </div>
                ) : (
                  <p className="drawer-ranges-empty">
                    El día entero está bloqueado. Desmarcalo para habilitar la selección de franjas específicas.
                  </p>
                )}
              </div>
            )}
          </div>
        </div>

        <div className="drawer-footer">
          <DrawerButton secondary onClick={onClose}>
            Cancelar
          </DrawerButton>
          <DrawerButton onClick={onApply}>
            Aplicar restricciones
          </DrawerButton>
        </div>
      </aside>
    </div>
  )
}