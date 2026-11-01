package ar.edu.uba.fiuba.connect.forum.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.util.Objects;

@Entity
@Table(name = "professorship_professors")
public class ProfessorshipProfessor {
    
    @Embeddable
    public static class Id implements Serializable {
        @Column(name = "professorship_id")
        private Long professorshipId;
        @Column(name = "professor_name")
        private String professorName;

        public Id() {}
        public Id(Long professorshipId, String professorName) {
            this.professorshipId = professorshipId;
            this.professorName = professorName;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            Id id = (Id) o;
            return Objects.equals(professorshipId, id.professorshipId) && Objects.equals(professorName, id.professorName);
        }
        @Override
        public int hashCode() { return Objects.hash(professorshipId, professorName); }
    }

    @EmbeddedId
    private Id id;

    @MapsId("professorshipId")
    @ManyToOne
    @JoinColumn(name = "professorship_id")
    private Professorship professorship;

    @Column(name = "professor_name", insertable = false, updatable = false)
    private String professorName;

    protected ProfessorshipProfessor() {}

    public Professorship getProfessorship() { return professorship; }
    public String getProfessorName() { return professorName; }
}
