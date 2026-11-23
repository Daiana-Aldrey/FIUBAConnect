package ar.edu.uba.fiuba.connect.connection.application;

import ar.edu.uba.fiuba.connect.user.domain.User;
import ar.edu.uba.fiuba.connect.user.infrastructure.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.text.Normalizer;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import static org.springframework.http.HttpStatus.*;

/**
 * Buscador de perfiles de estudiantes por nombre, para poder enviarles una
 * solicitud de conexión. Devuelve el estado de conexión de cada resultado en
 * la misma consulta para evitar una llamada extra por usuario.
 *
 * <p>Si la búsqueda no coincide con nadie, devuelve en su lugar perfiles
 * sugeridos ordenados por afinidad (materias, intereses, sede, turno y
 * carrera en común), con los mismos pesos que los matches sugeridos.
 */
@Service
@Transactional(readOnly = true)
public class UserSearchService {

    public static final int MIN_QUERY_LENGTH = 3;
    public static final int PAGE_SIZE = 10;
    private static final int MAX_TERMS = 5;

    public static final String MODE_SEARCH = "SEARCH";
    public static final String MODE_SUGGESTED = "SUGGESTED";

    /** Minúsculas y sin tildes en SQL; debe coincidir con {@link #normalize(String)}. */
    private static final String ACCENTS = "áéíóúüàèìòùâêîôûäëïöñ";
    private static final String PLAIN = "aeiouuaeiouaeiouaeion";

    private static final String FULL_NAME = normalizeSql("concat_ws(' ', pd.first_name, pd.last_name)");
    private static final String FIRST_NAME = normalizeSql("COALESCE(pd.first_name, '')");
    private static final String LAST_NAME = normalizeSql("COALESCE(pd.last_name, '')");

    private static final String PROFILE_COLUMNS = """
            SELECT u.id, pd.first_name, pd.last_name, pd.career_code, c.name AS career_name,
                   p.campus, p.shift, pd.avatar_url,
                   CASE
                     WHEN EXISTS (SELECT 1 FROM user_connections uc
                                  WHERE (uc.user_a_id = :me AND uc.user_b_id = u.id)
                                     OR (uc.user_a_id = u.id AND uc.user_b_id = :me)) THEN 'CONNECTED'
                     WHEN sent.id IS NOT NULL THEN 'PENDING_SENT'
                     WHEN received.id IS NOT NULL THEN 'PENDING_RECEIVED'
                     WHEN EXISTS (SELECT 1 FROM connection_rejection_cooldowns crc
                                  WHERE crc.requester_id = :me AND crc.target_id = u.id
                                    AND crc.rejected_at > :cooldownCutoff) THEN 'COOLDOWN'
                     ELSE 'NONE'
                   END AS connection_status,
                   COALESCE(sent.id, received.id) AS request_id,
                   COUNT(*) OVER () AS total_count
            """;

    private static final String PROFILE_JOINS = """
            FROM users u
            JOIN personal_data pd ON pd.user_id = u.id
            LEFT JOIN careers c ON c.code = pd.career_code
            LEFT JOIN preferences p ON p.user_id = u.id
            LEFT JOIN connection_requests sent
                   ON sent.status = 'PENDING' AND sent.from_user_id = :me AND sent.to_user_id = u.id
            LEFT JOIN connection_requests received
                   ON received.status = 'PENDING' AND received.from_user_id = u.id AND received.to_user_id = :me
            """;

    /** Usuarios que pueden aparecer en el buscador. */
    private static final String VISIBLE_USERS = """
            WHERE u.id <> :me
              AND u.account_status = 'ACTIVE'
              AND u.onboarding_completed = TRUE
              AND NOT EXISTS (
                  SELECT 1 FROM user_blocks ub
                  WHERE (ub.blocker_id = :me AND ub.blocked_id = u.id)
                     OR (ub.blocker_id = u.id AND ub.blocked_id = :me)
              )
            """;

    private static final String CAREER_FILTER = "  AND (CAST(:career AS VARCHAR) IS NULL OR pd.career_code = :career)\n";

    private static final String AFFINITY_CTES = """
            WITH my_subjects AS (
                SELECT DISTINCT subject_code, state
                FROM academic_subject_courses
                WHERE user_id = :me AND state IN ('IN_PROGRESS', 'COMPLETED')
            ),
            my_interests AS (
                SELECT DISTINCT interest FROM interests WHERE user_id = :me
            ),
            my_profile AS (
                SELECT pd.career_code, pr.campus, pr.shift
                FROM personal_data pd
                LEFT JOIN preferences pr ON pr.user_id = pd.user_id
                WHERE pd.user_id = :me
            ),
            candidate_subjects AS (
                SELECT cs.user_id,
                       COUNT(DISTINCT cs.subject_code) AS common_subjects,
                       SUM(CASE WHEN cs.state = 'IN_PROGRESS' AND ms.state = 'IN_PROGRESS' THEN 10 ELSE 4 END) AS subjects_score
                FROM academic_subject_courses cs
                JOIN my_subjects ms ON ms.subject_code = cs.subject_code
                WHERE cs.state IN ('IN_PROGRESS', 'COMPLETED')
                GROUP BY cs.user_id
            ),
            candidate_interests AS (
                SELECT ci.user_id, COUNT(DISTINCT ci.interest) AS common_interests
                FROM interests ci
                JOIN my_interests mi ON mi.interest = ci.interest
                GROUP BY ci.user_id
            )
            """;

    private final UserRepository userRepository;
    private final NamedParameterJdbcTemplate jdbc;
    private final int rejectionCooldownHours;

    public UserSearchService(UserRepository userRepository,
                             JdbcTemplate jdbcTemplate,
                             @Value("${app.connection.rejection-cooldown-hours:24}") int rejectionCooldownHours) {
        this.userRepository = userRepository;
        this.jdbc = new NamedParameterJdbcTemplate(jdbcTemplate);
        this.rejectionCooldownHours = rejectionCooldownHours;
    }

    public UserSearchPageDTO search(String viewerGoogleId, String query, String careerCode, int page) {
        User viewer = userRepository.findByGoogleId(viewerGoogleId)
                .orElseThrow(() -> new ResponseStatusException(UNAUTHORIZED, "No hay una sesión activa"));
        if (!"ACTIVE".equals(viewer.getAccountStatus())) {
            throw new ResponseStatusException(FORBIDDEN, "Tu cuenta no está activa");
        }

        String normalizedQuery = query == null ? "" : normalize(query.trim()).replaceAll("\\s+", " ");
        if (normalizedQuery.length() < MIN_QUERY_LENGTH) {
            throw new ResponseStatusException(BAD_REQUEST,
                    "La búsqueda debe tener al menos " + MIN_QUERY_LENGTH + " caracteres");
        }
        if (page < 0) {
            throw new ResponseStatusException(BAD_REQUEST, "La página no puede ser negativa");
        }

        List<String> terms = Arrays.stream(normalizedQuery.split(" "))
                .filter(term -> !term.isBlank())
                .distinct()
                .limit(MAX_TERMS)
                .toList();

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("me", viewer.getId())
                .addValue("cooldownCutoff", rejectionCooldownHours > 0
                        ? OffsetDateTime.now().minusHours(rejectionCooldownHours)
                        : OffsetDateTime.now().plusYears(100)) // sin cooldown: ningún rechazo queda activo
                .addValue("career", careerCode == null || careerCode.isBlank() ? null : careerCode.trim())
                .addValue("prefix", escapeLike(normalizedQuery) + "%")
                .addValue("limit", PAGE_SIZE)
                .addValue("offset", page * PAGE_SIZE);

        StringBuilder termFilter = new StringBuilder();
        for (int i = 0; i < terms.size(); i++) {
            termFilter.append("  AND ").append(FULL_NAME).append(" LIKE :term").append(i).append(" ESCAPE '\\'\n");
            params.addValue("term" + i, "%" + escapeLike(terms.get(i)) + "%");
        }

        Page found = searchByName(termFilter.toString(), params);
        if (found.total() > 0) {
            return found.toDto(page, MODE_SEARCH);
        }
        if (page > 0) {
            // Una página vacía más allá del final no implica que la búsqueda no tenga resultados.
            long total = countByName(termFilter.toString(), params);
            if (total > 0) {
                return new Page(List.of(), total).toDto(page, MODE_SEARCH);
            }
        }
        return suggestByAffinity(params).toDto(page, MODE_SUGGESTED);
    }

    private Page searchByName(String termFilter, MapSqlParameterSource params) {
        String sql = PROFILE_COLUMNS
                + ", CASE WHEN " + FIRST_NAME + " LIKE :prefix ESCAPE '\\' OR "
                + LAST_NAME + " LIKE :prefix ESCAPE '\\' OR "
                + FULL_NAME + " LIKE :prefix ESCAPE '\\' THEN 0 ELSE 1 END AS search_rank\n"
                + PROFILE_JOINS
                + VISIBLE_USERS
                + termFilter
                + CAREER_FILTER
                // Primero quienes tienen un nombre o apellido que empieza con la búsqueda.
                + "ORDER BY search_rank, lower(pd.last_name), lower(pd.first_name), u.id\n"
                + "LIMIT :limit OFFSET :offset";
        return query(sql, params, false);
    }

    private long countByName(String termFilter, MapSqlParameterSource params) {
        String sql = "SELECT COUNT(*)\n" + PROFILE_JOINS + VISIBLE_USERS + termFilter + CAREER_FILTER;
        Long count = jdbc.queryForObject(sql, params, Long.class);
        return count == null ? 0 : count;
    }

    /**
     * Perfiles con los que todavía no hay conexión ni solicitud pendiente,
     * ordenados por afinidad con el usuario.
     */
    private Page suggestByAffinity(MapSqlParameterSource params) {
        String sql = AFFINITY_CTES
                + PROFILE_COLUMNS
                + """
                , COALESCE(cs.common_subjects, 0) AS common_subjects,
                  COALESCE(ci.common_interests, 0) AS common_interests,
                  (p.campus IS NOT NULL AND p.campus = mp.campus) AS same_campus,
                  (p.shift IS NOT NULL AND p.shift = mp.shift) AS same_shift,
                  (pd.career_code IS NOT NULL AND pd.career_code = mp.career_code) AS same_career,
                  (COALESCE(cs.subjects_score, 0)
                   + COALESCE(ci.common_interests, 0) * 3
                   + CASE WHEN p.campus IS NOT NULL AND p.campus = mp.campus THEN 2 ELSE 0 END
                   + CASE WHEN p.shift IS NOT NULL AND p.shift = mp.shift THEN 2 ELSE 0 END
                   + CASE WHEN pd.career_code IS NOT NULL AND pd.career_code = mp.career_code THEN 1 ELSE 0 END
                  ) AS match_score
                """
                + PROFILE_JOINS
                + """
                LEFT JOIN my_profile mp ON TRUE
                LEFT JOIN candidate_subjects cs ON cs.user_id = u.id
                LEFT JOIN candidate_interests ci ON ci.user_id = u.id
                """
                + VISIBLE_USERS
                + """
                  AND sent.id IS NULL
                  AND received.id IS NULL
                  AND NOT EXISTS (SELECT 1 FROM user_connections uc
                                  WHERE (uc.user_a_id = :me AND uc.user_b_id = u.id)
                                     OR (uc.user_a_id = u.id AND uc.user_b_id = :me))
                """
                + CAREER_FILTER
                + "ORDER BY match_score DESC, common_subjects DESC, common_interests DESC, "
                + "lower(pd.last_name), lower(pd.first_name), u.id\n"
                + "LIMIT :limit OFFSET :offset";
        return query(sql, params, true);
    }

    private Page query(String sql, MapSqlParameterSource params, boolean withAffinity) {
        long[] total = {0};
        List<UserSearchResultDTO> rows = jdbc.query(sql, params, (rs, rowNum) -> {
            total[0] = rs.getLong("total_count");
            return toResult(rs, withAffinity);
        });
        return new Page(rows, total[0]);
    }

    private static UserSearchResultDTO toResult(ResultSet rs, boolean withAffinity) throws SQLException {
        long requestId = rs.getLong("request_id");
        boolean hasRequest = !rs.wasNull();
        String avatarUrl = rs.getString("avatar_url");
        String matchReason = null;
        if (withAffinity) {
            boolean sameCareer = rs.getBoolean("same_career");
            String reason = ConnectionService.buildMatchReason(
                    rs.getInt("common_subjects"), rs.getInt("common_interests"),
                    rs.getBoolean("same_campus"), rs.getBoolean("same_shift"));
            if ("Sugerencia por carrera".equals(reason)) {
                reason = sameCareer ? "Misma carrera" : "Estudiante de FIUBA";
            }
            matchReason = reason;
        }
        return new UserSearchResultDTO(
                rs.getLong("id"),
                fullName(rs.getString("first_name"), rs.getString("last_name")),
                rs.getString("career_code"),
                rs.getString("career_name"),
                rs.getString("campus"),
                rs.getString("shift"),
                avatarUrl == null || avatarUrl.isBlank() ? null : avatarUrl,
                rs.getString("connection_status"),
                hasRequest ? requestId : null,
                matchReason
        );
    }

    static String normalize(String text) {
        String lower = text.toLowerCase(Locale.ROOT).replace('ñ', 'n');
        return Normalizer.normalize(lower, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
    }

    private static String normalizeSql(String expression) {
        return "translate(lower(" + expression + "), '" + ACCENTS + "', '" + PLAIN + "')";
    }

    private static String escapeLike(String term) {
        return term.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static String fullName(String firstName, String lastName) {
        String name = ((firstName == null ? "" : firstName) + " " + (lastName == null ? "" : lastName)).trim();
        return name.isEmpty() ? "Estudiante" : name;
    }

    private record Page(List<UserSearchResultDTO> results, long total) {
        UserSearchPageDTO toDto(int page, String mode) {
            int totalPages = (int) ((total + PAGE_SIZE - 1) / PAGE_SIZE);
            return new UserSearchPageDTO(results, page, PAGE_SIZE, total, totalPages, mode);
        }
    }

    public record UserSearchResultDTO(
            Long userId,
            String name,
            String careerCode,
            String careerName,
            String campus,
            String shift,
            String avatarUrl,
            String connectionStatus, // NONE, PENDING_SENT, PENDING_RECEIVED, CONNECTED, COOLDOWN
            Long requestId,
            String matchReason       // solo en modo SUGGESTED
    ) {}

    /**
     * @param mode {@code SEARCH} si hubo coincidencias por nombre, o {@code SUGGESTED}
     *             si no las hubo y se devuelven perfiles sugeridos por afinidad.
     */
    public record UserSearchPageDTO(
            List<UserSearchResultDTO> results,
            int page,
            int pageSize,
            long total,
            int totalPages,
            String mode
    ) {}
}
