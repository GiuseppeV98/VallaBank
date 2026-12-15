
package com.vallabank.backend.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class SecurityMonitoringFilter extends OncePerRequestFilter {

    private static final Logger LOG =
            LoggerFactory.getLogger(SecurityMonitoringFilter.class);

    // =====================================================
    // 1. ENDPOINT SENSIBILI
    // =====================================================

    private static final Set<String> SENSITIVE_PATHS = Set.of(
        "/api/auth/login",
        "/api/onboarding/register",
        "/api/onboarding/activate",
        "/api/auth/password/forgot",
        "/api/auth/password/reset",
        "/api/auth/password/change",
        "/api/me/accounts"
);

    // =====================================================
    // 2. ENDPOINT PUBBLICI
    // =====================================================

    private static final Set<String> PUBLIC_PATHS = Set.of(
        "/api/auth/login",
        "/api/onboarding/register",
        "/api/onboarding/activate",
        "/api/auth/password/forgot",
        "/api/auth/password/reset"
);

    // =====================================================
    // 3. ENDPOINT PER IL CICLO DI VITA DEI CONTI
    // =====================================================

    private static final Pattern LIFECYCLE_PATH =
            Pattern.compile(
                    "^/api/me/accounts/" +
                    "[0-9a-fA-F]{8}" +
                    "(-[0-9a-fA-F]{4}){3}" +
                    "-[0-9a-fA-F]{12}" +
                    "/(block|unblock|close)$"
            );

    private boolean isLifecyclePath(String path) {
        return LIFECYCLE_PATH.matcher(path).matches();
    }

    // =====================================================
    // 4. DIPENDENZE E CONTATORI
    // =====================================================

    private final JdbcTemplate jdbcTemplate;

    private final ConcurrentHashMap<String, Window> windows =
            new ConcurrentHashMap<>();

    private final int publicMax;
    private final int authFailuresMax;
    private final long windowNanos;

    // =====================================================
    // 5. COSTRUTTORE
    // =====================================================

    public SecurityMonitoringFilter(
            JdbcTemplate jdbcTemplate,

            @Value("${vallabank.security.public-max:20}")
            int publicMax,

            @Value("${vallabank.security.auth-failures-max:20}")
            int authFailuresMax,

            @Value("${vallabank.security.window-seconds:900}")
            long windowSeconds
    ) {

        if (publicMax < 1
                || authFailuresMax < 1
                || windowSeconds < 1) {

            throw new IllegalArgumentException(
                    "Configurazione rate limiting non valida"
            );
        }

        this.jdbcTemplate = jdbcTemplate;
        this.publicMax = publicMax;
        this.authFailuresMax = authFailuresMax;

        this.windowNanos =
                TimeUnit.SECONDS.toNanos(windowSeconds);
    }

    // =====================================================
    // 6. FILTRO PRINCIPALE DELLE RICHIESTE HTTP
    // =====================================================

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain chain
    ) throws ServletException, IOException {

        // Percorso relativo al contesto applicativo.
        String path = request.getRequestURI()
                .substring(request.getContextPath().length());

        // Metodo HTTP: GET, POST, PUT, DELETE...
        String method = request.getMethod();

        // Indirizzo IP visto dal server.
        String client = request.getRemoteAddr();

        // Verifica se la richiesta riguarda le API.
        boolean api = path.startsWith("/api/");
        // Richieste utilizzate dal frontend per inizializzare
        // e verificare la sessione HTTP.
        //
        // Se è presente un header Authorization, la richiesta
        // non beneficia di questa eccezione.

        boolean sessionBootstrap =
        "GET".equals(method)
        && request.getHeader("Authorization") == null
        && (
                "/api/me".equals(path)
                || "/api/auth/csrf".equals(path)
        );
        // Verifica se è un endpoint pubblico.
        boolean publicEndpoint =
                "POST".equals(method)
                && PUBLIC_PATHS.contains(path);

        // Nuovo Blocco 12:
        // riconoscimento delle operazioni sullo stato.
        boolean lifecycleEndpoint =
                "POST".equals(method)
                && isLifecyclePath(path);

        // Una richiesta è sensibile se è un POST
        // su un endpoint già noto oppure una richiesta
        // di blocco, sblocco o chiusura del conto.
        boolean sensitive =
                "POST".equals(method)
                && (
                    SENSITIVE_PATHS.contains(path)
                    || lifecycleEndpoint
                );

        // =================================================
        // 7. NORMALIZZAZIONE DELLE URL SENSIBILI
        // =================================================

        // Tutte le operazioni sul ciclo di vita
        // condividono lo stesso gruppo di rate limiting.
        //
        // In questo modo un utente non può ottenere
        // contatori separati cambiando UUID o azione.

        String rateLimitScope = lifecycleEndpoint
                ? "/api/me/accounts/{id}/lifecycle"
                : path;

        // =================================================
        // 8. RATE LIMITING DELLE API SENSIBILI
        // =================================================

        if (sensitive && !recordHit(
                "PUBLIC:" + client + ":" + rateLimitScope,
                publicMax
        )) {

            reject(response);

            audit("RATE_LIMIT", 429);

            return;
        }

        // =================================================
        // 9. LIMITAZIONE DELLE AUTENTICAZIONI FALLITE
        // =================================================

        // Dopo un numero eccessivo di risposte 401,
        // ulteriori richieste API protette provenienti
        // dallo stesso IP vengono temporaneamente bloccate.

        if (api
        && !publicEndpoint
        && !sessionBootstrap
        && isAtLimit(
                "AUTH:" + client,
                authFailuresMax
        )) {

        reject(response);

        audit("RATE_LIMIT", 429);

        return;
        }

        // =================================================
        // 10. ESECUZIONE DELLA RICHIESTA
        // =================================================

        int status = 500;

        try {

            chain.doFilter(request, response);

            status = response.getStatus();

        } finally {

            // Registriamo i fallimenti di autenticazione
            // per le API non pubbliche.
            if (api
                && status == 401
                && !publicEndpoint
                && !sessionBootstrap) {

                recordHit(
                        "AUTH:" + client,
                        authFailuresMax
                );
                }

            // Individuiamo il tipo di evento.
           // Una verifica anonima della sessione non costituisce
// necessariamente un tentativo di autenticazione fallito.

        String eventType =
                sessionBootstrap && status == 401
                ? null
                : eventType(
                        path,
                        method,
                        status
                );

            // Registriamo l'evento nel database.
            if (eventType != null) {
                audit(eventType, status);
            }
        }
    }

    // =====================================================
    // 11. RISPOSTA HTTP 429
    // =====================================================

    private void reject(HttpServletResponse response)
            throws IOException {

        response.setStatus(429);

        response.setHeader(
                "Retry-After",
                String.valueOf(
                        TimeUnit.NANOSECONDS.toSeconds(windowNanos)
                )
        );

        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");

        response.getWriter().write(
                "{\"error\":\"Too many requests\"}"
        );
    }

    // =====================================================
    // 12. CONTROLLO LIMITE GIA' RAGGIUNTO
    // =====================================================

    private boolean isAtLimit(String key, int limit) {

        Window window = windows.get(key);

        if (window == null) {
            return false;
        }

        long now = System.nanoTime();

        return now - window.startedAt() < windowNanos
                && window.hits() >= limit;
    }

    // =====================================================
    // 13. REGISTRAZIONE DI UNA RICHIESTA
    // =====================================================

    private boolean recordHit(String key, int limit) {

        long now = System.nanoTime();

        // Pulizia delle finestre scadute.
        if (windows.size() > 10_000) {

            windows.entrySet().removeIf(entry ->
                    now - entry.getValue().startedAt()
                            >= windowNanos
            );

            // Impedisce una crescita incontrollata
            // dei contatori nella memoria applicativa.
            if (windows.size() > 10_000
                    && !windows.containsKey(key)) {

                return false;
            }
        }

        AtomicBoolean allowed =
                new AtomicBoolean(false);

        windows.compute(key, (ignored, old) -> {

            // Prima richiesta oppure finestra scaduta.
            if (old == null
                    || now - old.startedAt() >= windowNanos) {

                allowed.set(true);

                return new Window(
                        now,
                        1
                );
            }

            // Limite già raggiunto.
            if (old.hits() >= limit) {
                return old;
            }

            // Richiesta ancora consentita.
            allowed.set(true);

            return new Window(
                    old.startedAt(),
                    old.hits() + 1
            );
        });

        return allowed.get();
    }

    // =====================================================
    // 14. IDENTIFICAZIONE DELL'EVENTO DI SICUREZZA
    // =====================================================

    private String eventType(
            String path,
            String method,
            int status
    ) {

        // Un fallimento di autenticazione deve
        // essere registrato come evento AUTH_FAILURE.
        if (status == 401
                && path.startsWith("/api/")) {

            return "AUTH_FAILURE";
        }

        // Registriamo qui soltanto gli eventi POST.
        if (!"POST".equals(method)) {
            return null;
        }

        // Nuovo Blocco 12:
        // blocco, sblocco e chiusura conti.
        if (isLifecyclePath(path)) {
            return "ACCOUNT_LIFECYCLE";
        }

        // Eventi già gestiti nei blocchi precedenti.
        return switch (path) {

            case "/api/onboarding/register"
                    -> "REGISTER_REQUEST";

            case "/api/onboarding/activate"
                    -> "ACTIVATION_REQUEST";

            case "/api/auth/password/forgot"
                    -> "PASSWORD_RESET_REQUEST";

            case "/api/auth/password/reset"
                    -> "PASSWORD_RESET";

            case "/api/auth/password/change"
                    -> "PASSWORD_CHANGE";

            case "/api/me/accounts"
                    -> "ACCOUNT_OPENING";

            default -> null;
        };
    }

    // =====================================================
    // 15. SALVATAGGIO DEGLI EVENTI NEL DATABASE
    // =====================================================

    private void audit(String type, int status) {

        try {

            jdbcTemplate.update(
                    """
                    INSERT INTO security_audit_events
                        (event_type, http_status)
                    VALUES (?, ?)
                    """,
                    type,
                    status
            );

        } catch (DataAccessException ex) {

            // Un problema nel registro non deve
            // modificare una risposta HTTP già prodotta.
            LOG.error(
                    "Impossibile registrare evento di sicurezza: {}",
                    type,
                    ex
            );
        }
    }

    // =====================================================
    // 16. STRUTTURA DELLA FINESTRA TEMPORALE
    // =====================================================

    private record Window(
            long startedAt,
            int hits
    ) {}
}
