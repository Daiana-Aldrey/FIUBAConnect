import { useEffect, type CSSProperties, type ReactNode } from "react"
import { DAYS_LIST, HOURS_OPTIONS } from "./constants"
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
      className={`button ${secondary ? "button-secondary" : ""}`}
      onClick={onClick}
      style={{
        display: "inline-flex",
        alignItems: "center",
        justifyContent: "center",
        gap: "8px",
        padding: "0 20px",
        height: "42px",
        borderRadius: "8px",
        fontSize: "13px",
        fontWeight: 600,
        cursor: "pointer",
        transition: "all 0.15s ease",
        border: secondary ? "1px solid #d1d5db" : "1px solid #1c3a27",
        background: secondary ? "#ffffff" : "#1c3a27",
        color: secondary ? "#111827" : "#ffffff",
        boxShadow: secondary ? "none" : "0 2px 4px rgba(0,0,0,0.08)",
        ...style,
      }}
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
    <div
      className="drawer-overlay"
      onMouseDown={onClose}
      style={{
        position: "fixed",
        inset: 0,
        zIndex: 100,
        background: "rgba(13, 28, 23, 0.4)",
        display: "flex",
        justifyContent: "flex-end",
        animation: "drawerFadeIn 0.3s ease forwards",
      }}
    >
      <aside
        className="restrictions-drawer"
        onMouseDown={(event) => event.stopPropagation()}
        style={{
          position: "relative", // Marco de referencia para el toast flotante
          width: "calc(100vw - 250px)",
          maxWidth: "100%",
          height: "100vh",
          display: "flex",
          flexDirection: "column",
          padding: "20px 36px 24px 36px",
          boxSizing: "border-box",
          background: "#ffffff",
          boxShadow: "-8px 0 24px rgba(0,0,0,0.12)",
          animation: "drawerSlideIn 0.38s cubic-bezier(0.16, 1, 0.3, 1) forwards",
        }}
      >
        
        {restrictionError && (
          <div
            role="alert"
            style={{
              position: "absolute",
              top: "20px",
              right: "80px",
              zIndex: 50,
              background: "#fef2f2",
              border: "1px solid #fecaca",
              color: "#991b1b",
              padding: "10px 16px",
              borderRadius: "8px",
              fontSize: "12px",
              fontWeight: 600,
              boxShadow: "0 4px 14px rgba(0,0,0,0.1)",
              pointerEvents: "none",
              maxWidth: "380px",
              animation: "drawerFadeIn 0.2s ease forwards",
            }}
          >
            {restrictionError}
          </div>
        )}

        <div style={{ flexShrink: 0 }}>
          <div className="drawer-head" style={{ display: "flex", justifyContent: "space-between", alignItems: "flex-start" }}>
            <div>
              <p className="eyebrow" style={{ letterSpacing: "0.08em" }}>PREFERENCIAS</p>
              <h2 style={{ fontSize: "22px", margin: "4px 0 6px 0", color: "#111827" }}>Mis restricciones</h2>
            </div>
            <button
              onClick={onClose}
              style={{
                border: "1px solid #d1d5db",
                background: "#ffffff",
                width: "34px",
                height: "34px",
                borderRadius: "8px",
                fontSize: "18px",
                fontWeight: 600,
                color: "#111827",
                cursor: "pointer",
                display: "grid",
                placeItems: "center",
                transition: "all 0.15s ease",
              }}
            >
              ✕
            </button>
          </div>
          <p className="drawer-intro" style={{ fontSize: "13px", marginBottom: "20px", color: "#6b7280" }}>
            Configurá el objetivo de cursada, modalidad y los límites de horarios.
          </p>
        </div>

        <div
          style={{
            flex: 1,
            overflowY: "auto",
            scrollbarGutter: "stable",
            paddingRight: "6px",
            display: "flex",
            flexDirection: "column",
            gap: "24px",
          }}
        >
          <div className="restriction-group" style={{ padding: "0 0 24px 0", borderBottom: "1px solid #e5e7eb" }}>
            <strong style={{ fontSize: "14px", color: "#111827" }}>Cantidad de materias a cursar</strong>
            <p style={{ fontSize: "12px", margin: "4px 0 12px 0", color: "#6b7280" }}>
              Definí cuántas materias querés incluir en tu plan para este cuatrimestre.
            </p>
            <div style={{ display: "flex", gap: "10px" }}>
              {[1, 2, 3, 4, 5, 6].map((count) => (
                <button
                  key={count}
                  onClick={() => setTargetSubjectsCount(count)}
                  style={{
                    flex: 1,
                    height: "40px",
                    borderRadius: "8px",
                    border: targetSubjectsCount === count ? "1px solid #1c3a27" : "1px solid #d1d5db",
                    background: targetSubjectsCount === count ? "#1c3a27" : "#ffffff",
                    color: targetSubjectsCount === count ? "#ffffff" : "#111827",
                    fontSize: "13px",
                    fontWeight: 600,
                    cursor: "pointer",
                    transition: "all 0.15s ease",
                  }}
                >
                  {count} {count === 1 ? "materia" : "materias"}
                </button>
              ))}
            </div>
          </div>

          <div className="restriction-group" style={{ padding: "0 0 24px 0", borderBottom: "1px solid #e5e7eb" }}>
            <strong style={{ fontSize: "14px", color: "#111827" }}>Cátedras y comisiones preferidas</strong>
            <p style={{ fontSize: "12px", margin: "4px 0 14px 0", color: "#6b7280" }}>
              Hacé clic en una materia para fijar una comisión específica o dejarla en "Cualquiera".
            </p>

            <div style={{ display: "grid", gridTemplateColumns: "repeat(3, 1fr)", gap: "10px" }}>
              {subjectGroups.map((group) => {
                const selectedCommission = preferredCommissions[group.subjectName]
                const isSelected = selectedSubjectConfig === group.subjectName
                return (
                  <button
                    key={group.subjectName}
                    onClick={() => setSelectedSubjectConfig(isSelected ? null : group.subjectName)}
                    style={{
                      display: "flex",
                      flexDirection: "column",
                      alignItems: "flex-start",
                      justifyContent: "center",
                      padding: "10px 12px",
                      borderRadius: "8px",
                      border: isSelected ? "1px solid #1c3a27" : "1px solid #d1d5db",
                      background: isSelected ? "#f8faf9" : "#ffffff",
                      cursor: "pointer",
                      boxSizing: "border-box",
                      textAlign: "left",
                      transition: "all 0.15s ease",
                    }}
                  >
                    <span style={{ fontSize: "12px", fontWeight: 700, color: "#111827" }}>{group.subjectName}</span>
                    <span style={{ fontSize: "10px", color: selectedCommission ? "#2d6a4f" : "#6b7280", marginTop: "2px", fontWeight: 600 }}>
                      {selectedCommission ? `Comisión: ${selectedCommission}` : "Cualquier comisión"}
                    </span>
                  </button>
                )
              })}
            </div>

            {selectedSubjectConfig && (
              <div style={{ marginTop: "16px", padding: "18px", background: "#f8faf9", border: "1px solid #e5e7eb", borderRadius: "10px" }}>
                <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: "12px" }}>
                  <strong style={{ fontSize: "13px", color: "#111827" }}>
                    Comisiones habilitadas para {selectedSubjectConfig}
                  </strong>
                  <button
                    onClick={() => setSelectedSubjectConfig(null)}
                    style={{ border: 0, background: "none", cursor: "pointer", fontSize: "12px", color: "#6b7280", fontWeight: 700 }}
                  >
                    Cerrar
                  </button>
                </div>

                <div style={{ display: "flex", flexDirection: "column", gap: "8px" }}>
                  <label style={{ display: "flex", alignItems: "center", gap: "10px", padding: "8px 12px", background: "#ffffff", border: "1px solid #e5e7eb", borderRadius: "6px", fontSize: "12px", cursor: "pointer", color: "#111827" }}>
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
                      key={`${commission.sectionCode}-${commission.professor}`}
                      style={{ display: "flex", alignItems: "center", justifyContent: "space-between", padding: "8px 12px", background: "#ffffff", border: "1px solid #e5e7eb", borderRadius: "6px", fontSize: "12px", cursor: "pointer", color: "#111827" }}
                    >
                      <div style={{ display: "flex", alignItems: "center", gap: "10px" }}>
                        <input
                          type="radio"
                          name={`comm-${selectedSubjectConfig}`}
                          checked={preferredCommissions[selectedSubjectConfig] === commission.professor}
                          onChange={() => setPreferredCommissions({
                            ...preferredCommissions,
                            [selectedSubjectConfig]: commission.professor,
                          })}
                        />
                        <strong>{commission.professor}</strong>
                      </div>
                      <span style={{ fontSize: "11px", color: "#6b7280" }}>{commission.scheduleSummary}</span>
                    </label>
                  ))}
                </div>
              </div>
            )}
          </div>

          <div className="restriction-group" style={{ padding: "0 0 24px 0", borderBottom: "1px solid #e5e7eb" }}>
            <strong style={{ fontSize: "14px", color: "#111827" }}>Modalidad preferida</strong>
            <p style={{ fontSize: "12px", margin: "4px 0 14px 0", color: "#6b7280" }}>
              Priorizá el formato de cursada que mejor se adapte a tu rutina.
            </p>
            <div style={{ display: "flex", gap: "10px", width: "fit-content" }}>
              {["Presencial", "Híbrida", "Virtual"].map((value) => (
                <button
                  key={value}
                  className={`choice-chip-btn ${modality === value ? "active" : ""}`}
                  onClick={() => setModality(value)}
                  style={{
                    fontSize: "13px",
                    padding: "8px 22px",
                    borderRadius: "8px",
                    border: modality === value ? "1px solid #1c3a27" : "1px solid #d1d5db",
                    background: modality === value ? "#1c3a27" : "#ffffff",
                    color: modality === value ? "#ffffff" : "#111827",
                    fontWeight: 600,
                    cursor: "pointer",
                    transition: "all 0.15s ease",
                  }}
                >
                  {value}
                </button>
              ))}
            </div>
          </div>

          <div className="restriction-group" style={{ padding: "0 0 24px 0", borderBottom: "1px solid #e5e7eb" }}>
            <strong style={{ fontSize: "14px", color: "#111827" }}>Restricciones por día</strong>
            <p style={{ fontSize: "12px", margin: "4px 0 14px 0", color: "#6b7280" }}>
              Hacé clic en un día para definir sus horarios no disponibles.
            </p>
            <div style={{ display: "grid", gridTemplateColumns: "repeat(6, 1fr)", gap: "10px" }}>
              {DAYS_LIST.map((day) => {
                const isFullBlocked = blockedDays.includes(day)
                const dayRanges = timeRestrictions.filter((restriction) => restriction.day === day)
                const isSelected = selectedDayConfig === day
                const hasRestriction = isFullBlocked || dayRanges.length > 0
                return (
                  <button
                    key={day}
                    className={`choice-chip-btn ${isSelected ? "active" : ""} ${hasRestriction ? "has-restriction" : ""}`}
                    onClick={() => {
                      setSelectedDayConfig(isSelected ? null : day)
                      setRestrictionError(null)
                    }}
                    style={{
                      display: "inline-flex",
                      alignItems: "center",
                      justifyContent: "center",
                      gap: "6px",
                      height: "42px",
                      width: "100%",
                      padding: "0 8px",
                      fontSize: "13px",
                      fontWeight: 600,
                      border: isSelected ? "1px solid #1c3a27" : "1px solid #d1d5db",
                      borderRadius: "8px",
                      background: isSelected ? "#1c3a27" : "#ffffff",
                      color: isSelected ? "#ffffff" : "#111827",
                      cursor: "pointer",
                      boxSizing: "border-box",
                      whiteSpace: "nowrap",
                    }}
                  >
                    <span>{day.slice(0, 3)}</span>
                    {isFullBlocked && <span style={{ fontSize: "10px", background: "#f97316", color: "#ffffff", padding: "2px 7px", borderRadius: "4px", lineHeight: "1", fontWeight: 700 }}>Ocupado</span>}
                    {!isFullBlocked && dayRanges.length > 0 && <span style={{ fontSize: "10px", background: "#2d6a4f", color: "#ffffff", padding: "2px 7px", borderRadius: "4px", lineHeight: "1", fontWeight: 700 }}>{dayRanges.length} {dayRanges.length === 1 ? "franja" : "franjas"}</span>}
                  </button>
                )
              })}
            </div>

            {selectedDayConfig && (
              <div style={{ marginTop: "16px", padding: "20px", background: "#f8faf9", border: "1px solid #e5e7eb", borderRadius: "10px" }}>
                <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: "14px" }}>
                  <strong style={{ fontSize: "14px", color: "#111827" }}>Configuración de horarios para el {selectedDayConfig}</strong>
                  <button
                    onClick={() => {
                      setSelectedDayConfig(null)
                      setRestrictionError(null)
                    }}
                    style={{ border: 0, background: "none", cursor: "pointer", fontSize: "13px", color: "#6b7280", fontWeight: 700 }}
                  >
                    Cerrar
                  </button>
                </div>

                <label style={{ display: "inline-flex", alignItems: "center", gap: "10px", fontSize: "13px", fontWeight: 600, cursor: "pointer", marginBottom: "14px", color: "#111827" }}>
                  <input
                    type="checkbox"
                    style={{ width: "16px", height: "16px", cursor: "pointer" }}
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
                  <div style={{ borderTop: "1px solid #e5e7eb", paddingTop: "14px" }}>
                    <span style={{ fontSize: "12px", color: "#6b7280", display: "block", marginBottom: "10px" }}>
                      O agregá franjas horarias no disponibles para cursar:
                    </span>

                    {timeRestrictions.filter((restriction) => restriction.day === selectedDayConfig).length > 0 && (
                      <div style={{ maxHeight: "140px", overflowY: "auto", paddingRight: "4px", marginBottom: "12px" }}>
                        {timeRestrictions.filter((restriction) => restriction.day === selectedDayConfig).map((restriction) => (
                          <div key={restriction.id} style={{ display: "flex", justifyContent: "space-between", alignItems: "center", padding: "8px 14px", background: "#ffffff", border: "1px solid #e5e7eb", borderRadius: "6px", marginBottom: "8px", fontSize: "13px", color: "#111827" }}>
                            <span><strong>{restriction.from} hs</strong> — <strong>{restriction.to} hs</strong></span>
                            <button onClick={() => onRemoveTimeRestriction(restriction.id)} style={{ border: 0, background: "none", cursor: "pointer", color: "#6b7280", fontWeight: 700, fontSize: "14px" }}>✕</button>
                          </div>
                        ))}
                      </div>
                    )}

                    <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr auto", gap: "12px", alignItems: "end", marginTop: "12px" }}>
                      <div style={{ display: "flex", flexDirection: "column", gap: "4px" }}>
                        <span style={{ fontSize: "12px", color: "#6b7280", fontWeight: 500 }}>Desde</span>
                        <select value={newFrom} onChange={(event) => { setNewFrom(event.target.value); setRestrictionError(null) }} style={{ width: "100%", height: "40px", padding: "0 12px", borderRadius: "6px", border: "1px solid #e5e7eb", fontSize: "13px", color: "#111827", background: "#ffffff", boxSizing: "border-box", outline: "none" }}>
                          {HOURS_OPTIONS.map((hour) => <option key={hour} value={hour}>{hour}</option>)}
                        </select>
                      </div>
                      <div style={{ display: "flex", flexDirection: "column", gap: "4px" }}>
                        <span style={{ fontSize: "12px", color: "#6b7280", fontWeight: 500 }}>Hasta</span>
                        <select value={newTo} onChange={(event) => { setNewTo(event.target.value); setRestrictionError(null) }} style={{ width: "100%", height: "40px", padding: "0 12px", borderRadius: "6px", border: "1px solid #e5e7eb", fontSize: "13px", color: "#111827", background: "#ffffff", boxSizing: "border-box", outline: "none" }}>
                          {HOURS_OPTIONS.map((hour) => <option key={hour} value={hour}>{hour}</option>)}
                        </select>
                      </div>
                      <DrawerButton secondary onClick={() => onAddTimeRestriction(selectedDayConfig)} style={{ height: "40px", padding: "0 20px" }}>
                        + Agregar franja
                      </DrawerButton>
                    </div>
                  </div>
                ) : (
                  <p style={{ fontSize: "12px", color: "#6b7280", margin: 0 }}>
                    El día entero está bloqueado. Desmarcalo para habilitar la selección de franjas específicas.
                  </p>
                )}
              </div>
            )}
          </div>
        </div>

        <div style={{ flexShrink: 0, paddingTop: "18px", marginTop: "auto", borderTop: "1px solid #e5e7eb", background: "#ffffff", display: "flex", justifyContent: "flex-end", gap: "12px" }}>
          <DrawerButton secondary onClick={onClose} style={{ height: "42px", padding: "0 28px", minWidth: "120px" }}>
            Cancelar
          </DrawerButton>
          <DrawerButton onClick={onApply} style={{ height: "42px", padding: "0 32px", minWidth: "180px" }}>
            Aplicar restricciones
          </DrawerButton>
        </div>
      </aside>
    </div>
  )
}