package ar.edu.uba.fiuba.connect.scheduler.domain;

import ar.edu.uba.fiuba.connect.user.domain.Campus;
import java.util.List;

public record Section(
    String id,
    String subjectCode,
    String professor,
    Campus campus,
    Modality modality,
    List<TimeInterval> schedules
) {

    public Campus effectiveCampus() {
        return campus != null ? campus : Campus.PASEO_COLON;
    }

}