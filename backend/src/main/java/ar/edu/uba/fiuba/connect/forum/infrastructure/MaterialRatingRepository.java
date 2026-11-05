package ar.edu.uba.fiuba.connect.forum.infrastructure;

import ar.edu.uba.fiuba.connect.forum.domain.MaterialRating;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MaterialRatingRepository extends JpaRepository<MaterialRating, MaterialRating.Id> {}
