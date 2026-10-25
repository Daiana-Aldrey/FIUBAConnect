import { useEffect, type CSSProperties, type ReactNode } from "react"
import { CAMPUS_OPTIONS, DAYS_LIST, HOURS_OPTIONS } from "./constants"
import type { RestrictionsDrawerProps } from "./types"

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
  selectedSubjectConfig,
  setSelectedSubjectConfig,
  subjectGroups,
  modality,
  setModality,
  preferredCampus,
  setPreferredCampus,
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
  useEffect(() => {
    if (restrictionError) {
      const timer = setTimeout(() => {
        setRestrictionError(null)
      }, 1400)

      return () => clearTimeout(timer)
    }
  }, [restrictionError, setRestrictionError])

  if (!open) return null

  return (
    <div className="drawer-overlay" onMouseDown={onClose}>
      <aside
        className="restrictions-drawer"
        onMouseDown={(event) => event.stopPropagation()}
      >
        {restrictionError && (
          <div role="alert" className="drawer-toast-error">
            {restrictionError}
          </div>
        )}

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
            Configurá el objetivo de cursada, sede, modalidad y los límites de horarios.
          </p>
        </div>

        <div className="drawer-body">
          <div className="restriction-group">
            <strong>Cantidad de materias a cursar</strong>
            <p>
              Definí cuántas materias querés incluir en tu plan para este cuatrimestre.
            </p>
            <div className="drawer-count-grid">
              {[1, 2, 3, 4, 5, 6].map((count) => (
                <button
                  key={count}
                  type="button"
                  className={`choice-chip-btn ${targetSubjectsCount === count ? "active" : ""}`}
                  onClick={() => setTargetSubjectsCount(count)}
                >
                  {count} {count === 1 ? "materia" : "materias"}
                </button>
              ))}
            </div>
          </div>

          <div className="restriction-group">
            <strong>Cátedras y comisiones preferidas</strong>
            <p>
              Hacé clic en una materia para fijar una comisión específica o dejarla en "Cualquiera".
            </p>

            <div className="drawer-subject-grid">
              {subjectGroups.map((group) => {
                const selectedCommission = preferredCommissions[group.subjectName]
                const isSelected = selectedSubjectConfig === group.subjectName
                return (
                  <button
                    key={group.subjectCode}
                    type="button"
                    className={`drawer-subject-btn ${isSelected ? "active" : ""}`}
                    onClick={() => setSelectedSubjectConfig(isSelected ? null : group.subjectName)}
                  >
                    <span className="drawer-subject-title">{group.subjectName}</span>
                    <span className={`drawer-subject-sub ${selectedCommission ? "selected" : ""}`}>
                      {selectedCommission ? `Comisión: ${selectedCommission}` : "Cualquier comisión"}
                    </span>
                  </button>
                )
              })}
            </div>

            {selectedSubjectConfig && (
              <div className="drawer-subpanel">
                <div className="drawer-subpanel-head">
                  <strong>
                    Comisiones habilitadas para {selectedSubjectConfig}
                  </strong>
                  <button
                    type="button"
                    onClick={() => setSelectedSubjectConfig(null)}
                  >
                    Cerrar
                  </button>
                </div>

                <div className="drawer-radio-list">
                  <label className="drawer-radio-item">
                    <input
                      type="radio"
                      name={`comm-${selectedSubjectConfig}`}
                      checked={!preferredCommissions[selectedSubjectConfig]}
                      onChange={() => {
                        const updated = { ...preferredCommissions }
                        delete updated[selectedSubjectConfig]
                        setPreferredCommissions(updated)
                      }}
                    />
                    <span>Cualquier comisión disponible (Recomendado)</span>
                  </label>

                  {subjectGroups.find((group) => group.subjectName === selectedSubjectConfig)?.commissions.map((commission) => (
                    <label
                      key={commission.id}
                      className="drawer-radio-item space-between"
                    >
                      <div className="drawer-radio-label">
                        <input
                          type="radio"
                          name={`comm-${selectedSubjectConfig}`}
                          checked={preferredCommissions[selectedSubjectConfig] === commission.professor}
                          onChange={() => setPreferredCommissions({
                            ...preferredCommissions,
                            [selectedSubjectConfig]: commission.professor,
                          })}
                        />
                        <strong>{commission.professor} (Curso: {commission.sectionCode})</strong>
                      </div>
                      <span className="drawer-radio-schedule">{commission.scheduleSummary}</span>
                    </label>
                  ))}
                </div>
              </div>
            )}
          </div>

          <div className="restriction-group">
            <strong>Modalidad y sede preferidas</strong>
            <p>
              Priorizá el formato y la sede de cursada que mejor se adapten a tu rutina.
            </p>
            <div className="drawer-chip-row">
              {["Presencial", "Híbrida", "Virtual"].map((value) => (
                <button
                  key={value}
                  type="button"
                  className={`choice-chip-btn ${modality === value ? "active" : ""}`}
                  onClick={() => setModality(value)}
                >
                  {value}
                </button>
              ))}
            </div>
            <div className="drawer-chip-row" style={{ marginTop: "10px" }}>
              {CAMPUS_OPTIONS.map((option) => (
                <button
                  key={option.label}
                  type="button"
                  className={`choice-chip-btn ${preferredCampus === option.value ? "active" : ""}`}
                  onClick={() => setPreferredCampus(option.value)}
                >
                  Sede: {option.label}
                </button>
              ))}
            </div>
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