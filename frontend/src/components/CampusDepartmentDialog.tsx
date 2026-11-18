import { useRef } from 'react';
import { useModalDialog } from '../hooks/useModalDialog';
import { campusSites, type CampusDepartment } from '../data/campusDepartments';
import { campusFloors } from '../data/campusFloors';
import '../features/reviews/review-form.css';

type CampusDepartmentDialogProps = {
  department: CampusDepartment;
  onClose: () => void;
  onViewFloor: () => void;
};

export default function CampusDepartmentDialog({ department, onClose, onViewFloor }: CampusDepartmentDialogProps) {
  const closeButton = useRef<HTMLButtonElement>(null);
  const dialog = useModalDialog(closeButton);
  const site = campusSites[department.sede];
  const floor = campusFloors.find(item => item.id === department.piso);

  return (
    <dialog ref={dialog} className="review-dialog campus-department-dialog"
            aria-labelledby="campus-department-title"
            onCancel={event => { event.preventDefault(); onClose(); }}
            onKeyDown={event => {
              if (event.key !== 'Tab') return;
              const controls = event.currentTarget.querySelectorAll<HTMLElement>('button:not([disabled]), a[href]');
              const first = controls[0], last = controls[controls.length - 1];
              if (event.shiftKey && document.activeElement === first) {
                event.preventDefault(); last?.focus();
              } else if (!event.shiftKey && document.activeElement === last) {
                event.preventDefault(); first?.focus();
              }
            }}>
      <header className="review-dialog-heading">
        <h2 id="campus-department-title">{department.officialName ?? department.name}</h2>
        <button ref={closeButton} className="btn btn--secondary" type="button"
                aria-label="Cerrar ficha" onClick={onClose}>×</button>
      </header>
      <div className="review-form-body campus-department-details">
        <dl>
          <div><dt>Sede y dirección</dt><dd>{site.label}<br />{site.address}</dd></div>
          {floor && <div><dt>Piso</dt><dd>{floor.label}</dd></div>}
          {!!department.telefonos?.length && (
            <div><dt>Teléfonos</dt><dd><ul>{department.telefonos.map(phone => {
              const digits = phone.replace(/\D/g, '').replace(/^0/, '');
              return <li key={phone}><a href={`tel:+${digits.startsWith('54') ? digits : `54${digits}`}`}>{phone}</a></li>;
            })}</ul></dd></div>
          )}
          {!!department.correos?.length && (
            <div><dt>Correos</dt><dd><ul>{department.correos.map(email => (
              <li key={email}><a href={`mailto:${email}`}>{email}</a></li>
            ))}</ul></dd></div>
          )}
          {department.horarioAtencion && <div><dt>Horario de atención</dt><dd>{department.horarioAtencion}</dd></div>}
        </dl>
        {department.sede === 'paseo-colon' && !department.ubicacionExactaConocida && (
          <p className="campus-department-pending">Ubicación exacta pendiente</p>
        )}
      </div>
      <footer className="review-compose-footer">
        <div className="review-compose-actions">
          <a className="btn btn--secondary" href={department.fuenteOficial}
             target="_blank" rel="noopener noreferrer">Información oficial</a>
          {department.sede === 'paseo-colon' && floor && (
            <button className="btn btn--primary" type="button" onClick={onViewFloor}>Ver piso</button>
          )}
        </div>
      </footer>
    </dialog>
  );
}
