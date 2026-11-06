CREATE TABLE work_groups (
    id BIGSERIAL PRIMARY KEY,
    section_id BIGINT NOT NULL REFERENCES course_sections(id),
    owner_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    member_count INTEGER NOT NULL,
    capacity INTEGER NOT NULL,
    proposal TEXT NOT NULL CHECK (btrim(proposal) <> ''),
    availability TEXT,
    accepting_requests BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT work_group_occupancy CHECK (member_count >= 1 AND member_count <= capacity)
);

CREATE INDEX idx_work_groups_open_section
    ON work_groups (section_id, created_at DESC, id DESC) WHERE accepting_requests;

-- Una solicitud aceptada registra la incorporación al grupo.
CREATE TABLE work_group_join_requests (
    id BIGSERIAL PRIMARY KEY,
    group_id BIGINT NOT NULL REFERENCES work_groups(id) ON DELETE CASCADE,
    applicant_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    status VARCHAR(12) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'ACCEPTED', 'REJECTED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    decided_at TIMESTAMPTZ,
    UNIQUE (group_id, applicant_id),
    CHECK ((status = 'PENDING') = (decided_at IS NULL))
);

CREATE INDEX idx_work_group_join_requests_applicant
    ON work_group_join_requests (applicant_id, created_at DESC, id DESC);
