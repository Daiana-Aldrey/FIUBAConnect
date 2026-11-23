package ar.edu.uba.fiuba.connect.forum.application;

import ar.edu.uba.fiuba.connect.forum.api.ForumController.PostSummaryDto;
import ar.edu.uba.fiuba.connect.forum.api.ForumPostMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

import static ar.edu.uba.fiuba.connect.forum.application.ForumPostQueries.SUMMARY_COLUMNS;

/**
 * Feed personalizado "Para vos" basado en un grafo de conocimiento ponderado.
 *
 * <p>Cada publicación candidata recibe un puntaje que combina cinco señales:</p>
 * <ol>
 *   <li><b>Materias</b>: cursando (3), recursando (2.5), seguida (2), correlativa habilitada (1.5), ya cursada (1).</li>
 *   <li><b>Afinidad por tags</b> ({@code user_tag_affinity}), saturada: {@code 2.5 · (1 − e^(−afinidad/5))}.</li>
 *   <li><b>Grafo social</b>: autor conectado (2) o compañero de grupo de trabajo (1.5).</li>
 *   <li><b>Calidad comunitaria</b>: {@code q = ln(1+likes) − 0.7·ln(1+dislikes) + 0.3·ln(1+comentarios)}, saturada a
 *       {@code 2 · (1 − e^(−q/2))} para que un post muy votado de otra materia no tape lo relevante (mínimo −1).</li>
 *   <li><b>Frescura</b>: {@code 2.5 · e^(−días/10)}.</li>
 * </ol>
 * <p>Se penalizan las publicaciones ya vistas (−1.5). Se excluye el contenido
 * propio y el de usuarios bloqueados. La señal que más aporta se devuelve como {@code recommendation_reason}.</p>
 */
@Service
public class ForumGraphFeedService {

    static final int MAX_SIZE = 30;
    static final int MAX_AGE_DAYS = 180;

    public enum FeedSort {
        RELEVANT,
        RECENT
    }

    public record FeedItemDto(PostSummaryDto post, double score, String recommendation_reason, String reason_kind) {}

    public record FeedResponse(List<FeedItemDto> items, int page, int size, boolean has_more,
                               int total_elements, int total_pages) {}

    /** Filtros opcionales del buscador de "Para vos"; se aplican antes de paginar. */
    public record FeedFilter(String query, String type, String subjectCode) {}

    private static final String BASE_SQL = """
            WITH my_plan AS (
                SELECT career_code, plan_code FROM academic_profiles WHERE user_id = :u
            ), cbc_complete AS (
                SELECT EXISTS (
                    SELECT 1 FROM my_plan mp
                    JOIN academic_subjects cbc ON cbc.career_code = mp.career_code AND cbc.plan_code = mp.plan_code AND cbc.is_cbc
                ) AND NOT EXISTS (
                    SELECT 1 FROM my_plan mp
                    JOIN academic_subjects cbc ON cbc.career_code = mp.career_code AND cbc.plan_code = mp.plan_code AND cbc.is_cbc
                    WHERE NOT EXISTS (
                        SELECT 1 FROM academic_approved_subjects a
                        WHERE a.user_id = :u AND a.career_code = mp.career_code AND a.plan_code = mp.plan_code AND a.subject_code = cbc.code
                    )
                ) AS ok
            ), earned AS (
                SELECT COALESCE(SUM(s.credits), 0) AS total
                FROM my_plan mp
                JOIN academic_approved_subjects a ON a.user_id = :u AND a.career_code = mp.career_code AND a.plan_code = mp.plan_code
                JOIN academic_subjects s ON s.career_code = mp.career_code AND s.plan_code = mp.plan_code AND s.code = a.subject_code
            ), academic AS (
                SELECT subject_code, 3.0 AS w, 'IN_PROGRESS' AS why
                FROM academic_subject_courses WHERE user_id = :u AND state = 'IN_PROGRESS'
                UNION ALL
                SELECT r.subject_code, 2.5, 'RETAKEN' FROM academic_subject_retakes r
                WHERE r.user_id = :u AND NOT EXISTS (
                    SELECT 1 FROM academic_approved_subjects a
                    WHERE a.user_id = r.user_id AND a.career_code = r.career_code AND a.plan_code = r.plan_code AND a.subject_code = r.subject_code)
                UNION ALL
                SELECT subject_code, 1.0, 'COMPLETED'
                FROM academic_subject_courses WHERE user_id = :u AND state = 'COMPLETED'
                UNION ALL
                SELECT s.code, 1.5, 'ENABLED'
                FROM academic_subjects s
                JOIN my_plan mp ON mp.career_code = s.career_code AND mp.plan_code = s.plan_code
                CROSS JOIN cbc_complete cc
                CROSS JOIN earned e
                WHERE NOT s.is_cbc
                  AND e.total >= s.min_approved_credits
                  AND (NOT s.requires_cbc OR cc.ok)
                  AND NOT EXISTS (SELECT 1 FROM academic_approved_subjects a
                                  WHERE a.user_id = :u AND a.career_code = s.career_code AND a.plan_code = s.plan_code AND a.subject_code = s.code)
                  AND NOT EXISTS (SELECT 1 FROM academic_subject_courses c
                                  WHERE c.user_id = :u AND c.career_code = s.career_code AND c.plan_code = s.plan_code AND c.subject_code = s.code)
                  AND NOT EXISTS (
                      SELECT 1 FROM academic_prerequisites ap
                      WHERE ap.career_code = s.career_code AND ap.plan_code = s.plan_code AND ap.subject_code = s.code
                        AND NOT EXISTS (SELECT 1 FROM academic_approved_subjects a
                                        WHERE a.user_id = :u AND a.career_code = ap.career_code
                                          AND a.plan_code = ap.plan_code AND a.subject_code = ap.required_code))
            ), all_subjects AS (
                SELECT fsc.forum_subject_code AS code, ac.w, ac.why,
                       (ac.why IN ('IN_PROGRESS', 'RETAKEN', 'ENABLED')) AS is_primary
                FROM academic ac JOIN forum_subject_codes fsc ON fsc.code = ac.subject_code
                UNION ALL
                SELECT subject_code, 2.0, 'FOLLOWED', true FROM followed_subjects WHERE user_id = :u
                UNION ALL
                SELECT pr.subject_code, 2.0, 'FOLLOWED', true
                FROM followed_professorships fp
                JOIN professorships pr ON pr.id = fp.professorship_id
                WHERE fp.user_id = :u
            ), my_subjects AS (
                SELECT code, MAX(w) AS w, (array_agg(why ORDER BY w DESC))[1] AS why,
                       BOOL_OR(is_primary) AS is_primary
                FROM all_subjects GROUP BY code
            ), group_members AS (
                SELECT id AS group_id, owner_id AS user_id FROM work_groups
                UNION
                SELECT group_id, applicant_id FROM work_group_join_requests WHERE status = 'ACCEPTED'
            ), social AS (
                SELECT CASE WHEN user_a_id = :u THEN user_b_id ELSE user_a_id END AS other, 2.0 AS w, 'CONNECTION' AS why
                FROM user_connections WHERE user_a_id = :u OR user_b_id = :u
                UNION ALL
                SELECT m2.user_id, 1.5, 'GROUP'
                FROM group_members m1 JOIN group_members m2 ON m2.group_id = m1.group_id AND m2.user_id <> :u
                WHERE m1.user_id = :u
            ), my_social AS (
                SELECT other, MAX(w) AS w, (array_agg(why ORDER BY w DESC))[1] AS why FROM social GROUP BY other
            ), scored AS (
                SELECT %s,
                       COALESCE(ms.w, 0) AS subject_w, ms.why AS subject_why,
                       COALESCE(ms.is_primary, false) AS is_primary,
                       CASE
                           WHEN ms.why IN ('IN_PROGRESS', 'RETAKEN') THEN 1
                           WHEN ms.why = 'ENABLED' THEN 2
                           WHEN ms.why = 'FOLLOWED' THEN 3
                           ELSE 4
                       END AS priority_tier,
                       COALESCE(ta.aff, 0) AS tag_aff, ta.top_tag,
                       COALESCE(so.w, 0) AS social_w, so.why AS social_why,
                       EXISTS (SELECT 1 FROM user_post_interactions upi
                               WHERE upi.user_id = :u AND upi.post_id = p.id
                                 AND upi.interaction_type IN ('VIEWED', 'COMMENTED', 'LIKED', 'DISLIKED', 'SAVED')) AS seen,
                       GREATEST(EXTRACT(EPOCH FROM (now() - p.created_at)) / 86400.0, 0) AS age_days
                %s
                LEFT JOIN my_subjects ms ON ms.code = p.subject_code
                LEFT JOIN my_social so ON so.other = p.author_id
                LEFT JOIN LATERAL (
                    SELECT SUM(a.weight) AS aff, (array_agg(tg.display_name ORDER BY a.weight DESC))[1] AS top_tag
                    FROM post_tags pt
                    JOIN user_tag_affinity a ON a.tag_id = pt.tag_id AND a.user_id = :u AND a.weight > 0
                    JOIN tags tg ON tg.id = pt.tag_id
                    WHERE pt.post_id = p.id
                ) ta ON true
                WHERE p.parent_id IS NULL
                  AND p.author_id <> :u
                  AND p.created_at > now() - make_interval(days => :maxAge)
                  AND NOT EXISTS (SELECT 1 FROM user_blocks ub
                                  WHERE (ub.blocker_id = :u AND ub.blocked_id = p.author_id)
                                     OR (ub.blocker_id = p.author_id AND ub.blocked_id = :u))
                  AND (ms.code IS NOT NULL OR ta.aff IS NOT NULL OR so.other IS NOT NULL
                       OR r.likes_count > 0 OR p.created_at > now() - interval '14 days')
                  %s
            ), quality AS (
                SELECT s.*,
                       ln(1 + s.likes_count) - 0.7 * ln(1 + s.dislikes_count) + 0.3 * ln(1 + s.comments_count) AS q_raw,
                       BOOL_OR(s.is_primary) OVER () AS has_primary
                FROM scored s
            )
            SELECT s.*,
                   s.subject_w AS c_subject,
                   2.5 * (1 - exp(-s.tag_aff / 5.0)) AS c_tag,
                   s.social_w AS c_social,
                   CASE WHEN s.q_raw >= 0 THEN 2.0 * (1 - exp(-s.q_raw / 2.0)) ELSE GREATEST(s.q_raw, -1) END AS c_quality,
                   2.5 * exp(-s.age_days / 10.0) AS c_fresh,
                   s.subject_w
                     + 2.5 * (1 - exp(-s.tag_aff / 5.0))
                     + s.social_w
                     + CASE WHEN s.q_raw >= 0 THEN 2.0 * (1 - exp(-s.q_raw / 2.0)) ELSE GREATEST(s.q_raw, -1) END
                     + 2.5 * exp(-s.age_days / 10.0)
                     - CASE WHEN s.seen THEN 1.5 ELSE 0 END AS score,
                   COUNT(*) OVER () AS total_elements
            FROM quality s
            %s
            LIMIT :limit OFFSET :offset
            """;

    private static final String RELEVANT_FILTER_AND_ORDER = """
            WHERE (NOT s.has_primary OR s.is_primary)
            ORDER BY s.priority_tier ASC, CASE WHEN s.has_primary THEN 0 ELSE s.likes_count END DESC, score DESC, s.created_at DESC, s.id DESC
            """;
    private static final String RECENT_FILTER_AND_ORDER = """
            ORDER BY CASE WHEN s.priority_tier IN (1, 2) THEN s.priority_tier ELSE 3 END ASC, s.created_at DESC, s.id DESC
            """;

    private final NamedParameterJdbcTemplate db;
    private final ForumInteractionService interactions;
    private final ForumPostService posts;

    public ForumGraphFeedService(NamedParameterJdbcTemplate db, ForumInteractionService interactions, ForumPostService posts) {
        this.db = db;
        this.interactions = interactions;
        this.posts = posts;
    }

    @Transactional
    public FeedResponse feed(Long userId, int page, int size) {
        return feed(userId, page, size, FeedSort.RELEVANT, null);
    }

    @Transactional
    public FeedResponse feed(Long userId, int page, int size, FeedSort sort, FeedFilter filter) {
        int pageSize = size <= 0 || size > MAX_SIZE ? 10 : size;
        int pageNumber = Math.max(page, 0);
        FeedSort effectiveSort = sort == null ? FeedSort.RELEVANT : sort;
        interactions.seedFromInterests(userId);

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("u", userId)
                .addValue("maxAge", MAX_AGE_DAYS)
                .addValue("limit", pageSize + 1)
                .addValue("offset", pageNumber * pageSize);

        String sql = BASE_SQL.formatted(
                SUMMARY_COLUMNS,
                ForumPostQueries.FROM_POSTS.replace("cr.user_id = ?", "cr.user_id = :u"),
                filterSql(filter, params),
                effectiveSort == FeedSort.RECENT ? RECENT_FILTER_AND_ORDER : RELEVANT_FILTER_AND_ORDER);

        int[] totalHolder = {0};
        List<Scored> rows = db.query(sql, params, (rs, n) -> {
            totalHolder[0] = rs.getInt("total_elements");
            return new Scored(
                    ForumPostMapper.summary(rs, n),
                    rs.getDouble("score"),
                    new Signals(rs.getDouble("c_subject"), rs.getString("subject_why"),
                            rs.getDouble("c_tag"), rs.getString("top_tag"),
                            rs.getDouble("c_social"), rs.getString("social_why"),
                            rs.getDouble("c_quality"), rs.getDouble("c_fresh")));
        });

        boolean hasMore = rows.size() > pageSize;
        List<Scored> pageRows = hasMore ? rows.subList(0, pageSize) : rows;
        int totalElements = rows.isEmpty() ? 0 : totalHolder[0];
        int totalPages = totalElements == 0 ? 0 : (int) Math.ceil((double) totalElements / pageSize);
        List<PostSummaryDto> withTags = posts.withTags(pageRows.stream().map(Scored::post).toList());
        List<FeedItemDto> items = new ArrayList<>();
        for (int i = 0; i < pageRows.size(); i++) {
            Scored row = pageRows.get(i);
            PostSummaryDto post = withTags.get(i);
            Reason reason = explain(row.signals(), post, effectiveSort);
            items.add(new FeedItemDto(post, Math.round(row.score() * 100) / 100.0, reason.text(), reason.kind()));
        }
        return new FeedResponse(items, pageNumber, pageSize, hasMore, totalElements, totalPages);
    }

    private static String filterSql(FeedFilter filter, MapSqlParameterSource params) {
        if (filter == null) return "";
        StringBuilder sql = new StringBuilder();
        if (filter.subjectCode() != null && !filter.subjectCode().isBlank()) {
            sql.append(" AND p.subject_code = :subjectCode");
            params.addValue("subjectCode", filter.subjectCode());
        }
        if ("MATERIAL".equals(filter.type())) {
            sql.append(" AND p.type = 'MATERIAL'");
        } else if ("QUESTION".equals(filter.type())) {
            sql.append(" AND COALESCE(p.type, 'QUESTION') <> 'MATERIAL'");
        }
        List<String> terms = ForumSearchService.terms(filter.query());
        for (int i = 0; i < terms.size(); i++) {
            String name = "term" + i;
            sql.append(" AND (").append(ForumSearchService.normalizeSql("p.title")).append(" LIKE :").append(name)
               .append(" OR ").append(ForumSearchService.normalizeSql("p.body")).append(" LIKE :").append(name)
               .append(" OR ").append(ForumSearchService.normalizeSql("fs.name")).append(" LIKE :").append(name)
               .append(" OR ").append(ForumSearchService.normalizeSql("COALESCE(pr.name, '')")).append(" LIKE :").append(name)
               .append(" OR ").append(ForumSearchService.normalizeSql("concat_ws(' ', pd.first_name, pd.last_name)")).append(" LIKE :").append(name)
               .append(" OR EXISTS (SELECT 1 FROM post_tags fpt JOIN tags ftg ON ftg.id = fpt.tag_id WHERE fpt.post_id = p.id AND ")
               .append(ForumSearchService.normalizeSql("ftg.display_name")).append(" LIKE :").append(name).append("))");
            params.addValue(name, "%" + ForumSearchService.escapeLike(terms.get(i)) + "%");
        }
        return sql.toString();
    }

    record Signals(double subject, String subjectWhy, double tag, String topTag,
                   double social, String socialWhy, double quality, double freshness) {}

    record Reason(String kind, String text) {}

    private record Scored(PostSummaryDto post, double score, Signals signals) {}

    /** Por debajo de este aporte una señal personal no alcanza para explicar la recomendación. */
    static final double MIN_PERSONAL_SIGNAL = 0.5;

    /**
     * Explica la recomendación según el modo activo:
     * - En Relevantes: "De materia en curso", "De materia habilitada" (o seguida), interés por tag/social,
     *   y "Muy valorado por la comunidad" solo si tiene likes positivos.
     * - En Más recientes: "De materia en curso" y "De materia habilitada" para esos bloques, y sin tag
     *   en el resto (para no mostrar etiquetas de popularidad o frescura redundantes).
     */
    static Reason explain(Signals s, PostSummaryDto post) {
        return explain(s, post, FeedSort.RELEVANT);
    }

    static Reason explain(Signals s, PostSummaryDto post, FeedSort sort) {
        String subject = post.subject() != null ? post.subject().name() : "esta materia";
        if ("IN_PROGRESS".equals(s.subjectWhy()) || "RETAKEN".equals(s.subjectWhy())) {
            return new Reason("SUBJECT", "De materia en curso");
        }
        if ("ENABLED".equals(s.subjectWhy())) {
            return new Reason("SUBJECT", "De materia habilitada");
        }
        if (sort == FeedSort.RECENT) {
            return new Reason("FRESH", null);
        }
        if ("FOLLOWED".equals(s.subjectWhy())) {
            return new Reason("SUBJECT", "Porque seguís " + subject);
        }
        double personal = Math.max(s.tag(), s.social());
        if (personal >= MIN_PERSONAL_SIGNAL) {
            if (personal == s.tag() && s.topTag() != null) {
                return new Reason("TAG", "Por tu interés en #" + s.topTag());
            }
            if (s.socialWhy() != null) {
                return "CONNECTION".equals(s.socialWhy())
                        ? new Reason("SOCIAL", "Publicado por tu conexión " + post.author().name())
                        : new Reason("SOCIAL", "Publicado por un compañero de grupo");
            }
        }
        if (post.likes_count() > 0) {
            return new Reason("QUALITY", "Muy valorado por la comunidad");
        }
        return new Reason("FRESH", null);
    }
}
