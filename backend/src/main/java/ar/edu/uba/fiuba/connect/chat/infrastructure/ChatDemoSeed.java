package ar.edu.uba.fiuba.connect.chat.infrastructure;

import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Component
@Profile("dev")
@Order(6)
public class ChatDemoSeed implements CommandLineRunner {

    private final JdbcTemplate db;

    public ChatDemoSeed(JdbcTemplate db) {
        this.db = db;
    }

    @Override
    public void run(String... args) {
        Long myUserId = db.query(
                "SELECT user_id FROM personal_data WHERE institutional_email = 'daldrey@fi.uba.ar'",
                (rs, rowNum) -> rs.getLong("user_id")
        ).stream().findFirst().orElse(null);

        if (myUserId == null) {
            return;
        }

        // Crear usuarios demo si no existen
        long nicolasId = getOrCreateDemoUser("seed-chat-nicolas", "Nicolás", "F.", "036", "Ingeniería en Informática", null);
        long martinaId = getOrCreateDemoUser("seed-chat-martina", "Martina", "G.", "036", "Ingeniería en Informática", null);
        long lautaroId = getOrCreateDemoUser("seed-chat-lautaro", "Lautaro", "R.", "035", "Ingeniería Electrónica", null);
        long tomasId = getOrCreateDemoUser("seed-chat-tomas", "Tomás", "Benítez", "036", "Ingeniería en Informática", "/demo-avatars/tomas.png");

        // Conexiones en user_connections:
        // Nicolás F. -> Activa
        ensureConnection(myUserId, nicolasId);

        // Martina G. -> Activa
        ensureConnection(myUserId, martinaId);

        // Lautaro R. -> NO activa (revocada / eliminada para demostrar modo solo lectura)
        removeConnection(myUserId, lautaroId);

        ensureConnection(myUserId, tomasId);

        // Crear o actualizar conversaciones
        long convNicolas = getOrCreateConversation(myUserId, nicolasId, "CONEXIÓN DIRECTA", "¡Genial! Entonces presentamos el formulario de permuta hoy.");
        long convMartina = getOrCreateConversation(myUserId, martinaId, "CONEXIÓN DIRECTA", "Subí el diagrama de clases al repo del TP Grupal.");
        long convTomas = getOrCreateConversation(myUserId, tomasId, "CONEXIÓN DIRECTA", "¡Hola! ¿Cómo va la cursada?");
        long convLautaro = getOrCreateConversation(myUserId, lautaroId, "CONEXIÓN DIRECTA", "Historial conservado en modo solo lectura.");

        // Mensajes para Nicolás F. (reproduciendo el diálogo exacto de la UI)
        seedNicolasMessages(convNicolas, myUserId, nicolasId);

        // Mensaje para Martina G.
        seedSingleMessageIfEmpty(convMartina, martinaId, "Subí el diagrama de clases al repo del TP Grupal.");

        seedSingleMessageIfEmpty(convTomas, tomasId, "¡Hola! ¿Cómo va la cursada?");

        // Mensaje para Lautaro R.
        seedSingleMessageIfEmpty(convLautaro, lautaroId, "Historial conservado en modo solo lectura.");
    }

    private long getOrCreateDemoUser(String googleId, String firstName, String lastName, String careerCode, String bio, String avatarUrl) {
        Long userId = db.query(
                "SELECT id FROM users WHERE google_id = ?",
                (rs, rowNum) -> rs.getLong("id"),
                googleId
        ).stream().findFirst().orElse(null);

        if (userId == null) {
            userId = db.queryForObject(
                    "INSERT INTO users (google_id, onboarding_completed, account_status) VALUES (?, TRUE, 'ACTIVE') RETURNING id",
                    Long.class,
                    googleId
            );
        }

        db.update("""
                INSERT INTO personal_data (user_id, institutional_email, first_name, last_name, career_code, bio, avatar_url)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (user_id) DO UPDATE SET
                    first_name = EXCLUDED.first_name,
                    last_name = EXCLUDED.last_name,
                    career_code = EXCLUDED.career_code,
                    avatar_url = EXCLUDED.avatar_url
                """,
                userId,
                googleId + "@fi.uba.ar",
                firstName,
                lastName,
                careerCode,
                bio,
                avatarUrl
        );

        return userId;
    }

    private void ensureConnection(long user1, long user2) {
        long a = Math.min(user1, user2);
        long b = Math.max(user1, user2);
        db.update("""
                INSERT INTO user_connections (user_a_id, user_b_id)
                VALUES (?, ?)
                ON CONFLICT DO NOTHING
                """, a, b);
    }

    private void removeConnection(long user1, long user2) {
        long a = Math.min(user1, user2);
        long b = Math.max(user1, user2);
        db.update("DELETE FROM user_connections WHERE user_a_id = ? AND user_b_id = ?", a, b);
    }

    private long getOrCreateConversation(long user1, long user2, String contextLabel, String lastMsg) {
        long a = Math.min(user1, user2);
        long b = Math.max(user1, user2);
        Long id = db.query(
                "SELECT id FROM conversations WHERE user_a_id = ? AND user_b_id = ?",
                (rs, rowNum) -> rs.getLong("id"),
                a, b
        ).stream().findFirst().orElse(null);

        if (id == null) {
            id = db.queryForObject("""
                    INSERT INTO conversations (user_a_id, user_b_id, context_label, last_message_text, last_message_at)
                    VALUES (?, ?, ?, ?, now())
                    RETURNING id
                    """, Long.class, a, b, contextLabel, lastMsg);
        } else {
            db.update("""
                    UPDATE conversations
                    SET context_label = ?, last_message_text = ?, last_message_at = now()
                    WHERE id = ?
                    """, contextLabel, lastMsg, id);
        }
        return id;
    }

    private void seedNicolasMessages(long convId, long myUserId, long nicolasId) {
        Integer count = db.queryForObject("SELECT COUNT(*) FROM messages WHERE conversation_id = ?", Integer.class, convId);
        if (count != null && count > 0) {
            return;
        }

        OffsetDateTime t1 = OffsetDateTime.now(ZoneOffset.UTC).minusMinutes(30);
        OffsetDateTime t2 = OffsetDateTime.now(ZoneOffset.UTC).minusMinutes(25);
        OffsetDateTime t3 = OffsetDateTime.now(ZoneOffset.UTC).minusMinutes(10);

        db.update("""
                INSERT INTO messages (conversation_id, sender_id, content, created_at, read_at)
                VALUES (?, ?, ?, ?, ?)
                """,
                convId,
                nicolasId,
                "¡Hola Daiana! Vi que aceptaste el match 1x1 para Algoritmos II. Yo estoy en la Comisión Méndez (C3) y necesito pasar a Buchwald (C1) por superposición laboral.",
                t1,
                t2
        );

        db.update("""
                INSERT INTO messages (conversation_id, sender_id, content, created_at, read_at)
                VALUES (?, ?, ?, ?, ?)
                """,
                convId,
                myUserId,
                "¡Hola Nicolás! Sí, a mí me queda perfecto el horario de la Comisión C3 de los martes y jueves. ¿Coordinamos para cargar la confirmación antes de las 18 hs?",
                t2,
                t3
        );

        db.update("""
                INSERT INTO messages (conversation_id, sender_id, content, created_at, read_at)
                VALUES (?, ?, ?, ?, ?)
                """,
                convId,
                nicolasId,
                "¡Genial! Entonces presentamos el formulario de permuta hoy. Mi padrón es 109.432 por si te lo pide el sistema al confirmar.",
                t3,
                null
        );
    }

    private void seedSingleMessageIfEmpty(long convId, long senderId, String text) {
        Integer count = db.queryForObject("SELECT COUNT(*) FROM messages WHERE conversation_id = ?", Integer.class, convId);
        if (count == null || count == 0) {
            db.update("""
                    INSERT INTO messages (conversation_id, sender_id, content, created_at, read_at)
                    VALUES (?, ?, ?, now() - interval '1 day', now())
                    """,
                    convId,
                    senderId,
                    text
            );
        }
    }
}
