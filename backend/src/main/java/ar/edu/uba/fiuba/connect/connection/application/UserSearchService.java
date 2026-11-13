package ar.edu.uba.fiuba.connect.connection.application;

import ar.edu.uba.fiuba.connect.user.domain.User;
import ar.edu.uba.fiuba.connect.user.infrastructure.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.text.Normalizer;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import static org.springframework.http.HttpStatus.*;

/**
 * Buscador de perfiles de estudiantes por nombre, para poder enviarles una
 * solicitud de conexión. Devuelve el estado de conexión de cada resultado en
 * la misma consulta para evitar una llamada extra por usuario.
 */
@Service
@Transactional(readOnly = true)
public class UserSearchService {

    public static final int MIN_QUERY_LENGTH = 2;
    public static final int MAX_LIMIT = 50;
    private static final int MAX_TERMS = 5;

    /** Minúsculas y sin tildes en SQL; debe coincidir con {@link #normalize(String)}. */
    private static final String ACCENTS = "áéíóúüàèìòùâêîôûäëïöñ";
    private static final String PLAIN = "aeiouuaeiouaeiouaeion";

    private static final String FULL_NAME = normalizeSql("concat_ws(' ', pd.first_name, pd.last_name)");
    private static final String FIRST_NAME = normalizeSql("COALESCE(pd.first_name, '')");
    private static final String LAST_NAME = normalizeSql("COALESCE(pd.last_name, '')");

    private final UserRepository userRepository;
    private final JdbcTemplate jdbcTemplate;
    private final int rejectionCooldownHours;

    public UserSearchService(UserRepository userRepository,
                             JdbcTemplate jdbcTemplate,
                             @Value("${app.connection.rejection-cooldown-hours:24}") int rejectionCooldownHours) {
        this.userRepository = userRepository;
        this.jdbcTemplate = jdbcTemplate;
        this.rejectionCooldownHours = rejectionCooldownHours;
    }

    public UserSearchPageDTO search(String viewerGoogleId, String query, String careerCode, int limit, int offset) {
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
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new ResponseStatusException(BAD_REQUEST, "El límite debe estar entre 1 y " + MAX_LIMIT);
        }
        if (offset < 0) {
            throw new ResponseStatusException(BAD_REQUEST, "El desplazamiento no puede ser negativo");
        }

        List<String> terms = Arrays.stream(normalizedQuery.split(" "))
                .filter(term -> !term.isBlank())
                .distinct()
                .limit(MAX_TERMS)
                .toList();

        Long viewerId = viewer.getId();
        OffsetDateTime cooldownCutoff = rejectionCooldownHours > 0
                ? OffsetDateTime.now().minusHours(rejectionCooldownHours)
                : OffsetDateTime.now().plusYears(100); // sin cooldown: ningún rechazo queda activo

        List<Object> params = new ArrayList<>();
        StringBuilder sql = new StringBuilder("""
            SELECT u.id, pd.first_name, pd.last_name, pd.career_code, c.name AS career_name,
                   p.campus, p.shift, pd.avatar_url,
                   CASE
                     WHEN EXISTS (SELECT 1 FROM user_connections uc
                                  WHERE (uc.user_a_id = ? AND uc.user_b_id = u.id)
                                     OR (uc.user_a_id = u.id AND uc.user_b_id = ?)) THEN 'CONNECTED'
                     WHEN sent.id IS NOT NULL THEN 'PENDING_SENT'
                     WHEN received.id IS NOT NULL THEN 'PENDING_RECEIVED'
                     WHEN EXISTS (SELECT 1 FROM connection_rejection_cooldowns crc
                                  WHERE crc.requester_id = ? AND crc.target_id = u.id
                                    AND crc.rejected_at > ?) THEN 'COOLDOWN'
                     ELSE 'NONE'
                   END AS connection_status,
                   COALESCE(sent.id, received.id) AS request_id,
                   CASE WHEN\s""");
        params.add(viewerId);
        params.add(viewerId);
        params.add(viewerId);
        params.add(cooldownCutoff);

        // Ranking: primero quienes tienen un nombre o apellido que empieza con la búsqueda.
        sql.append(FIRST_NAME).append(" LIKE ? ESCAPE '\\' OR ")
           .append(LAST_NAME).append(" LIKE ? ESCAPE '\\' OR ")
           .append(FULL_NAME).append(" LIKE ? ESCAPE '\\' THEN 0 ELSE 1 END AS search_rank\n");
        String prefix = escapeLike(normalizedQuery) + "%";
        params.add(prefix);
        params.add(prefix);
        params.add(prefix);

        sql.append("""
            FROM users u
            JOIN personal_data pd ON pd.user_id = u.id
            LEFT JOIN careers c ON c.code = pd.career_code
            LEFT JOIN preferences p ON p.user_id = u.id
            LEFT JOIN connection_requests sent
                   ON sent.status = 'PENDING' AND sent.from_user_id = ? AND sent.to_user_id = u.id
            LEFT JOIN connection_requests received
                   ON received.status = 'PENDING' AND received.from_user_id = u.id AND received.to_user_id = ?
            WHERE u.id <> ?
              AND u.account_status = 'ACTIVE'
              AND u.onboarding_completed = TRUE
              AND NOT EXISTS (
                  SELECT 1 FROM user_blocks ub
                  WHERE (ub.blocker_id = ? AND ub.blocked_id = u.id)
                     OR (ub.blocker_id = u.id AND ub.blocked_id = ?)
              )
            """);
        params.add(viewerId);
        params.add(viewerId);
        params.add(viewerId);
        params.add(viewerId);
        params.add(viewerId);

        for (String term : terms) {
            sql.append("  AND ").append(FULL_NAME).append(" LIKE ? ESCAPE '\\'\n");
            params.add("%" + escapeLike(term) + "%");
        }

        if (careerCode != null && !careerCode.isBlank()) {
            sql.append("  AND pd.career_code = ?\n");
            params.add(careerCode.trim());
        }

        // Se pide un elemento extra para saber si hay más páginas.
        sql.append("ORDER BY search_rank, lower(pd.last_name), lower(pd.first_name), u.id\nLIMIT ? OFFSET ?");
        params.add(limit + 1);
        params.add(offset);

        List<UserSearchResultDTO> rows = jdbcTemplate.query(sql.toString(), (rs, rowNum) -> {
            long requestId = rs.getLong("request_id");
            boolean hasRequest = !rs.wasNull();
            String avatarUrl = rs.getString("avatar_url");
            return new UserSearchResultDTO(
                    rs.getLong("id"),
                    fullName(rs.getString("first_name"), rs.getString("last_name")),
                    rs.getString("career_code"),
                    rs.getString("career_name"),
                    rs.getString("campus"),
                    rs.getString("shift"),
                    avatarUrl == null || avatarUrl.isBlank() ? null : avatarUrl,
                    rs.getString("connection_status"),
                    hasRequest ? requestId : null
            );
        }, params.toArray());

        boolean hasMore = rows.size() > limit;
        return new UserSearchPageDTO(hasMore ? rows.subList(0, limit) : rows, hasMore);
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

    public record UserSearchResultDTO(
            Long userId,
            String name,
            String careerCode,
            String careerName,
            String campus,
            String shift,
            String avatarUrl,
            String connectionStatus, // NONE, PENDING_SENT, PENDING_RECEIVED, CONNECTED, COOLDOWN
            Long requestId
    ) {}

    public record UserSearchPageDTO(List<UserSearchResultDTO> results, boolean hasMore) {}
}
