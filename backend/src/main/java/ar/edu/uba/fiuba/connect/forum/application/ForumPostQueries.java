package ar.edu.uba.fiuba.connect.forum.application;

/**
 * Fragmentos SQL compartidos para leer publicaciones con autor, materia, cátedra, tema y agregados
 * (comentarios y valoraciones de {@code content_ratings}).
 *
 * <p>El único parámetro posicional es el {@code user_id} del lector (para {@code vote_by_me}), que
 * aparece dentro de {@link #FROM_POSTS}. Cualquier filtro WHERE se agrega después.</p>
 */
public final class ForumPostQueries {
    private ForumPostQueries() {}

    /** Columnas que espera {@code ForumPostMapper.summary}. */
    public static final String SUMMARY_COLUMNS = "p.id, p.type, p.title, SUBSTRING(p.body FROM 1 FOR 200) AS excerpt, "
            + "p.outdated, p.created_at, p.subject_code, fs.name AS subject_name, p.professorship_id, "
            + "pr.name AS professorship_name, p.topic_id, t.name AS topic_name, p.material_kind, "
            + "u.id AS author_id, pd.first_name, pd.last_name, pd.avatar_url, "
            + "cc.comments_count, r.likes_count, r.dislikes_count, r.vote_by_me";

    /** Igual que {@link #SUMMARY_COLUMNS} pero con el cuerpo completo y la posición en el hilo. */
    public static final String DETAIL_COLUMNS = SUMMARY_COLUMNS + ", p.body, p.author_id AS post_author_id, "
            + "p.parent_id, p.root_id, p.depth, p.accepted, "
            + "(SELECT author_id FROM posts WHERE id = p.root_id) AS root_author_id";

    /** FROM con todos los joins y agregados. Requiere 1 parámetro: user_id del lector. */
    public static final String FROM_POSTS = "FROM posts p "
            + "JOIN forum_subjects fs ON fs.code = p.subject_code "
            + "LEFT JOIN professorships pr ON pr.id = p.professorship_id AND pr.subject_code = p.subject_code "
            + "LEFT JOIN topics t ON t.id = p.topic_id AND t.subject_code = p.subject_code "
            + "JOIN users u ON u.id = p.author_id "
            + "LEFT JOIN personal_data pd ON pd.user_id = u.id "
            // En una publicación raíz cuenta todos sus descendientes; en un comentario, sus respuestas directas.
            + "LEFT JOIN LATERAL (SELECT COUNT(*) AS comments_count FROM posts c "
            + "WHERE COALESCE(c.root_id, c.parent_id) = p.id) cc ON true "
            + "LEFT JOIN LATERAL ("
            + "SELECT COUNT(*) FILTER (WHERE cr.vote_type = 'LIKE') AS likes_count, "
            + "COUNT(*) FILTER (WHERE cr.vote_type = 'DISLIKE') AS dislikes_count, "
            + "MAX(cr.vote_type) FILTER (WHERE cr.user_id = ?) AS vote_by_me "
            + "FROM content_ratings cr WHERE cr.content_id = p.id AND ("
            + "CASE WHEN p.type = 'COMMENT' THEN cr.content_type = 'COMMENT' "
            + "ELSE cr.content_type IN ('POST_QUESTION', 'POST_MATERIAL') END)"
            + ") r ON true ";

    /** FROM sin agregados por lector, para conteos. */
    public static final String FROM_POSTS_COUNT = "FROM posts p ";
}
