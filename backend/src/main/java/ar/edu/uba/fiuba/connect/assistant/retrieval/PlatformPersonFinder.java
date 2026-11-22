package ar.edu.uba.fiuba.connect.assistant.retrieval;

import ar.edu.uba.fiuba.connect.assistant.application.AssistantPorts.PersonFinder;
import ar.edu.uba.fiuba.connect.assistant.application.AssistantPorts.PersonMatch;
import ar.edu.uba.fiuba.connect.connection.application.UserSearchService;
import ar.edu.uba.fiuba.connect.user.infrastructure.UserRepository;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/**
 * Delega en el buscador de Conexiones: el asistente devuelve exactamente lo que encontraría ese buscador
 * para el mismo usuario (cuentas activas, cooldowns y demás reglas incluidas).
 */
@Component
public class PlatformPersonFinder implements PersonFinder {

    private final UserRepository users;
    private final UserSearchService search;

    public PlatformPersonFinder(UserRepository users, UserSearchService search) {
        this.users = users;
        this.search = search;
    }

    @Override
    public List<PersonMatch> findByName(Long userId, String name) {
        return users.findById(userId)
                .map(viewer -> {
                    try {
                        return search.search(viewer.getGoogleId(), name, null, 0);
                    } catch (ResponseStatusException e) {
                        return null;
                    }
                })
                .filter(page -> page != null && UserSearchService.MODE_SEARCH.equals(page.mode()))
                .map(page -> page.results().stream()
                        .map(r -> new PersonMatch(r.userId(), r.name(), r.careerName()))
                        .toList())
                .orElse(List.of());
    }
}
