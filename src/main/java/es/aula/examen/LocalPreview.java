package es.aula.examen;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.servlet.Filter;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.net.URI;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
class LocalPreview {
    private static final String COOKIE = "__Host-ExamenPreview";
    private static final String ENTER = "/.examen-preview/start";
    private static final int BODY_LIMIT = 128 * 1024;
    private static final int RESPONSE_LIMIT = 1024 * 1024;
    private static final String POLICY = "camera=(), microphone=(), geolocation=(), display-capture=(), payment=(), usb=()";
    private static final long IDLE = TimeUnit.MINUTES.toMillis(15);
    private static final long BOOTSTRAP = TimeUnit.SECONDS.toMillis(30);
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Set<String> REQUEST_HEADERS = Set.of("accept", "content-type", "x-wp-nonce", "x-requested-with");
    private static final Map<String, View> VIEWS = new ConcurrentHashMap<>();
    private final String domain;
    private final String examOrigin;

    LocalPreview(@Value("${local.preview.domain:}") String domain,
                 @Value("${local.preview.exam-origin:}") String examOrigin) {
        this.domain = domain.strip().toLowerCase(Locale.ROOT);
        this.examOrigin = examOrigin.strip().toLowerCase(Locale.ROOT);
        if (!this.domain.isEmpty()) {
            if (!this.domain.matches("[a-z0-9-]+(?:\\.[a-z0-9-]+){2,}")
                    || !this.examOrigin.matches("https://[a-z0-9-]+(?:\\.[a-z0-9-]+)+")
                    || this.examOrigin.substring(8).endsWith("." + this.domain)
                    || this.examOrigin.equals("https://" + this.domain))
                throw new IllegalArgumentException("Configura un dominio HTTPS separado para la vista previa.");
        }
    }

    boolean available() { return !domain.isEmpty(); }
    String frameSource() { return available() ? " https://*." + domain : ""; }
    @FunctionalInterface interface Relay { JsonNode request(Map<String, String> payload) throws IOException; }

    private static class View {
        final String permit, task, initialPath, cookie = secret();
        final int port;
        final BooleanSupplier active;
        final Relay relay;
        String ticket = secret();
        volatile long expires = System.currentTimeMillis() + BOOTSTRAP;
        View(String permit, String task, int port, String path, BooleanSupplier active, Relay relay) {
            this.permit = permit; this.task = task; this.port = port; initialPath = path;
            this.active = active; this.relay = relay;
        }
    }

    String open(String permit, String task, int port, String path, BooleanSupplier active, Relay relay) {
        if (!available()) throw new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED, "Configura el dominio HTTPS de vista previa.");
        if (!validPath(path)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ruta de vista previa no válida.");
        synchronized (VIEWS) {
            VIEWS.entrySet().removeIf(entry -> entry.getValue().expires < System.currentTimeMillis());
            for (var entry : VIEWS.entrySet()) {
                var old = entry.getValue();
                if (old.permit.equals(permit) && old.task.equals(task) && old.port == port
                        && old.active.getAsBoolean()) {
                    synchronized (old) {
                        if (old.ticket == null && VIEWS.get(entry.getKey()) == old)
                            return "https://" + entry.getKey() + path;
                    }
                }
            }
            close(permit, task);
            if (VIEWS.size() >= 100) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
            String host = secret() + "." + domain;
            var view = new View(permit, task, port, path, active, relay);
            VIEWS.put(host, view);
            return "https://" + host + ENTER + "?ticket=" + view.ticket;
        }
    }

    void close(String permit, String task) {
        VIEWS.entrySet().removeIf(entry -> permit.equals(entry.getValue().permit)
            && (task == null || task.equals(entry.getValue().task)));
    }

    static boolean validPath(String value) {
        if (value == null || value.length() > 4096 || !value.startsWith("/") || value.startsWith("//")
                || value.indexOf('\\') >= 0 || value.startsWith("/.examen-preview/")) return false;
        try {
            URI uri = URI.create(value);
            String decoded = uri.getPath();
            return !uri.isAbsolute() && uri.getRawAuthority() == null && uri.getRawFragment() == null
                && decoded != null && !decoded.startsWith("//") && decoded.indexOf('\\') < 0
                && decoded.chars().noneMatch(Character::isISOControl);
        } catch (IllegalArgumentException ex) { return false; }
    }

    @Bean FilterRegistrationBean<Filter> localPreviewFilter() {
        var bean = new FilterRegistrationBean<Filter>((request, response, chain) -> {
            var req = (HttpServletRequest) request;
            String host = Objects.toString(req.getHeader("Host"), "").toLowerCase(Locale.ROOT);
            host = host.replaceFirst(":[0-9]+$", "");
            if (host.endsWith(".")) host = host.substring(0, host.length() - 1);
            if (available() && (host.equals(domain) || host.endsWith("." + domain))) {
                proxy(req, (HttpServletResponse) response, host);
            } else chain.doFilter(request, response);
        });
        bean.setOrder(Ordered.HIGHEST_PRECEDENCE + 20);
        return bean;
    }

    private void proxy(HttpServletRequest request, HttpServletResponse response, String host) throws IOException {
        String origin = "https://" + host;
        response.setHeader("Content-Security-Policy", "default-src 'self'; script-src 'self' 'unsafe-inline'; "
            + "style-src 'self' 'unsafe-inline'; img-src 'self' data:; font-src 'self' data:; connect-src 'self'; "
            + "form-action 'self'; frame-src 'none'; worker-src 'none'; object-src 'none'; base-uri 'self'; "
            + "frame-ancestors " + examOrigin + "; sandbox allow-same-origin allow-scripts allow-forms");
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Referrer-Policy", "no-referrer");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("X-DNS-Prefetch-Control", "off");
        response.setHeader("Permissions-Policy", POLICY);
        response.setHeader("Origin-Agent-Cluster", "?1");
        var view = VIEWS.get(host);
        long now = System.currentTimeMillis();
        if (view == null || !view.active.getAsBoolean()) {
            error(response, 404, "La vista previa se ha cerrado.");
            return;
        }
        String method = request.getMethod();
        String path = request.getRequestURI();
        synchronized (view) {
            if (now >= view.expires) {
                VIEWS.remove(host, view);
                error(response, 410, "La vista previa ha caducado. Vuelve a abrirla.");
                return;
            }
            if (ENTER.equals(path) && method.equals("GET") && view.ticket != null
                    && view.ticket.equals(request.getQueryString() != null
                        && request.getQueryString().startsWith("ticket=") ? request.getQueryString().substring(7) : "")) {
                view.ticket = null;
                view.expires = now + IDLE;
                response.addHeader("Set-Cookie", COOKIE + "=" + view.cookie + "; Path=/; Secure; HttpOnly; SameSite=Strict");
                response.setStatus(303);
                response.setHeader("Location", view.initialPath);
                return;
            }
            if (!previewCookie(request, view.cookie)) {
                error(response, 403, "Abre la vista previa desde la tarea.");
                return;
            }
            view.expires = now + IDLE;
        }
        if (!Set.of("GET", "HEAD", "POST").contains(method)) {
            error(response, 405, "Método web no disponible.");
            return;
        }
        if (method.equals("POST") && !origin.equals(request.getHeader("Origin"))) {
            error(response, 403, "Solo se admiten formularios de esta vista previa.");
            return;
        }
        String query = request.getQueryString();
        if (query != null) path += "?" + query;
        if (!validPath(path)) { error(response, 400, "Ruta web no válida."); return; }
        byte[] body = method.equals("POST") ? request.getInputStream().readNBytes(BODY_LIMIT + 1) : new byte[0];
        if (body.length > BODY_LIMIT) { error(response, 413, "El formulario supera 128 KiB."); return; }
        var payload = new HashMap<>(Map.of("op", "http-preview", "port", Integer.toString(view.port),
            "path", path, "method", method, "origin", origin, "body", Base64.getEncoder().encodeToString(body)));
        for (String name : REQUEST_HEADERS) {
            String value = request.getHeader(name);
            if (value != null && value.length() <= 2048) payload.put(name, value);
        }
        if (request.getCookies() != null) {
            var cookies = new StringJoiner("; ");
            for (Cookie cookie : request.getCookies()) {
                if (!cookie.getName().equals(COOKIE) && !cookie.getName().equalsIgnoreCase("JSESSIONID")
                        && cookie.getName().matches("[A-Za-z0-9_.-]+")
                        && cookie.getValue() != null && cookie.getValue().matches("[!-~&&[^;,\\x22\\\\]]*"))
                    cookies.add(cookie.getName() + "=" + cookie.getValue());
            }
            if (cookies.length() <= 8192) payload.put("cookie", cookies.toString());
        }
        try {
            JsonNode result = view.relay.request(payload);
            byte[] data = Base64.getDecoder().decode(result.path("body").asText());
            int status = result.path("status").asInt(-1);
            if (data.length > RESPONSE_LIMIT || status < 200 || status > 599)
                throw new IOException("Respuesta web inválida.");
            if (!view.active.getAsBoolean() || VIEWS.get(host) != view) {
                error(response, 410, "La vista previa se ha cerrado.");
                return;
            }
            String location = result.path("location").asText();
            if (status >= 300 && status < 400 && !location.isEmpty()) {
                String local = localRedirect(origin, path, location);
                if (local == null) { error(response, 403, "Redirección fuera de la vista previa bloqueada."); return; }
                response.setHeader("Location", local);
            }
            response.setStatus(status);
            String contentType = result.path("contentType").asText();
            if (safeHeader(contentType)) response.setContentType(contentType);
            else response.setContentType("application/octet-stream");
            for (var item : result.path("cookies")) {
                String cookie = localCookie(item.asText());
                if (cookie != null) response.addHeader("Set-Cookie", cookie);
            }
            if (!method.equals("HEAD") && status != 204 && status != 304) response.getOutputStream().write(data);
        } catch (IOException | RuntimeException e) {
            if (!response.isCommitted()) error(response, 502, "El servicio web de la VM no respondió o superó el límite.");
        }
    }

    static String localRedirect(String origin, String current, String location) {
        if (!safeHeader(location) || location.contains("\\")) return null;
        try {
            URI base = URI.create(origin);
            URI uri = base.resolve(current).resolve(location);
            if (!"https".equals(uri.getScheme()) || !base.getRawAuthority().equalsIgnoreCase(uri.getRawAuthority()))
                return null;
            String path = uri.getRawPath();
            if (uri.getRawQuery() != null) path += "?" + uri.getRawQuery();
            if (!validPath(path)) return null;
            return uri.getRawFragment() == null ? path : path + "#" + uri.getRawFragment();
        } catch (IllegalArgumentException ex) { return null; }
    }

    private static String localCookie(String header) {
        if (!safeHeader(header)) return null;
        String[] parts = header.split(";");
        String pair = parts[0].strip();
        int equals = pair.indexOf('=');
        if (equals <= 0 || !pair.substring(0, equals).matches("[A-Za-z0-9_.-]+")
                || pair.substring(0, equals).equalsIgnoreCase(COOKIE)) return null;
        var safe = new StringJoiner("; ").add(pair).add("Secure").add("SameSite=Strict");
        for (int i = 1; i < parts.length; i++) {
            String part = parts[i].strip(), lower = part.toLowerCase(Locale.ROOT);
            if (lower.startsWith("path=/") || lower.startsWith("expires=")
                    || lower.startsWith("max-age=") || lower.equals("httponly")) safe.add(part);
        }
        return safe.toString();
    }

    private static boolean previewCookie(HttpServletRequest req, String expected) {
        if (req.getCookies() == null) return false;
        for (Cookie cookie : req.getCookies())
            if (COOKIE.equals(cookie.getName()) && expected.equals(cookie.getValue())) return true;
        return false;
    }

    private static boolean safeHeader(String value) {
        return !value.isBlank() && value.length() <= 4096 && value.chars().noneMatch(Character::isISOControl);
    }

    private static String secret() {
        byte[] bytes = new byte[20];
        RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    private static void error(HttpServletResponse response, int status, String text) throws IOException {
        response.setStatus(status);
        response.setContentType("text/plain;charset=UTF-8");
        response.getWriter().write(text);
    }
}
