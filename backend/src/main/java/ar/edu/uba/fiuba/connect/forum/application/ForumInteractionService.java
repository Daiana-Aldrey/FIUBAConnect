package ar.edu.uba.fiuba.connect.forum.application;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.Map;

/**
 * Registra las aristas del grafo de conocimiento: qué hizo cada estudiante con cada publicación
 * ({@code user_post_interactions}) y cuánto le interesa cada tag ({@code user_tag_affinity}).
 *
 * <p>Los pesos reflejan cuánto esfuerzo implica cada acción: publicar pesa más que comentar,
 * y comentar o votar positivamente pesa más que abrir el post. Un voto negativo resta afinidad.
 * Las visitas solo suman afinidad una vez por día para que recargar la página no infle el grafo.</p>
 */
@Service
public class ForumInteractionService {

    public enum Interaction { AUTHORED, VIEWED, COMMENTED, LIKED, DISLIKED, SAVED }

    static final Map<Interaction, Double> TAG_WEIGHTS = Map.of(
            Interaction.AUTHORED, 4.0,
            Interaction.COMMENTED, 2.0,
            Interaction.LIKED, 3.0,
            Interaction.SAVED, 3.5,
            Interaction.VIEWED, 0.5,
            Interaction.DISLIKED, -1.0
    );

    /** Peso base para los tags que coinciden con los intereses elegidos en el onboarding. */
    static final double INTEREST_SEED_WEIGHT = 1.0;

    private final JdbcTemplate db;

    public ForumInteractionService(JdbcTemplate db) {
        this.db = db;
    }

    @Transactional
    public void record(Long userId, Long postId, Interaction interaction) {
        if (interaction == Interaction.VIEWED && viewedToday(userId, postId)) {
            db.update("UPDATE user_post_interactions SET count = count + 1, last_at = now() "
                    + "WHERE user_id = ? AND post_id = ? AND interaction_type = 'VIEWED'", userId, postId);
            return;
        }
        db.update("INSERT INTO user_post_interactions (user_id, post_id, interaction_type) VALUES (?, ?, ?) "
                + "ON CONFLICT (user_id, post_id, interaction_type) "
                + "DO UPDATE SET count = user_post_interactions.count + 1, last_at = now()",
                userId, postId, interaction.name());
        bumpTagAffinity(userId, postId, TAG_WEIGHTS.get(interaction));
    }

    /** Un voto retirado/cambiado o un post quitado de la biblioteca deja de contar como arista. */
    @Transactional
    public void retract(Long userId, Long postId, Interaction interaction) {
        int removed = db.update("DELETE FROM user_post_interactions WHERE user_id = ? AND post_id = ? AND interaction_type = ?",
                userId, postId, interaction.name());
        if (removed > 0) {
            bumpTagAffinity(userId, postId, -TAG_WEIGHTS.get(interaction));
        }
    }

    /**
     * Inicializa la afinidad con los tags que coinciden con los intereses del onboarding
     * (ej. DESARROLLO → #desarrollo). Idempotente: no pisa afinidades ya aprendidas.
     */
    public void seedFromInterests(Long userId) {
        db.update("INSERT INTO user_tag_affinity (user_id, tag_id, weight) "
                + "SELECT i.user_id, tg.id, ? FROM interests i JOIN tags tg ON tg.slug = lower(i.interest) "
                + "WHERE i.user_id = ? ON CONFLICT DO NOTHING", INTEREST_SEED_WEIGHT, userId);
    }

    private boolean viewedToday(Long userId, Long postId) {
        Integer n = db.queryForObject("SELECT COUNT(*) FROM user_post_interactions WHERE user_id = ? AND post_id = ? "
                + "AND interaction_type = 'VIEWED' AND last_at > now() - interval '1 day'", Integer.class, userId, postId);
        return n != null && n > 0;
    }

    private void bumpTagAffinity(Long userId, Long postId, double delta) {
        if (delta == 0) return;
        db.update("INSERT INTO user_tag_affinity (user_id, tag_id, weight, updated_at) "
                + "SELECT ?, pt.tag_id, GREATEST(?, 0), now() FROM post_tags pt WHERE pt.post_id = ? "
                + "ON CONFLICT (user_id, tag_id) DO UPDATE SET weight = GREATEST(user_tag_affinity.weight + ?, 0), updated_at = now()",
                userId, delta, postId, delta);
    }

    static Interaction fromVote(String voteType) {
        return "LIKE".equals(voteType == null ? null : voteType.toUpperCase(Locale.ROOT)) ? Interaction.LIKED : Interaction.DISLIKED;
    }
}
