package es.aula.connect;

import com.fasterxml.jackson.databind.JsonNode;
import com.jcraft.jsch.Session;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.TimeUnit;
import java.net.*;
import java.util.*;

final class RemoteWebPreview {
    private static final int REQUEST_LIMIT = 128 * 1024;
    private static final int RESPONSE_LIMIT = 1024 * 1024;
    private static final List<String> HEADERS = List.of("accept", "content-type", "cookie", "x-wp-nonce", "x-requested-with");

    static Map<String, Object> request(Session session, JsonNode request) throws Exception {
        int port = request.path("port").asInt(-1);
        String method = request.path("method").asText();
        String path = request.path("path").asText();
        String origin = request.path("origin").asText();
        if (port < 1 || port > 65535 || !Set.of("GET", "HEAD", "POST").contains(method)
                || !validTarget(path) || !origin.matches("https://[a-f0-9]{40}(?:\\.[a-z0-9-]+){3,}"))
            throw new IOException("Petición de vista previa inválida.");
        byte[] body = Base64.getDecoder().decode(request.path("body").asText());
        if (body.length > REQUEST_LIMIT || (!method.equals("POST") && body.length != 0))
            throw new IOException("Formulario demasiado grande.");
        // The destination is loopback on the SSH guest, never a browser-supplied host.
        int local = session.setPortForwardingL("127.0.0.1", 0, "127.0.0.1", port);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(12);
        HttpURLConnection connection = null;
        try {
            var url = URI.create("http://127.0.0.1:" + local + path).toURL();
            connection = (HttpURLConnection) url.openConnection(Proxy.NO_PROXY);
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(8000);
            connection.setRequestMethod(method);
            connection.setRequestProperty("Accept-Encoding", "identity");
            connection.setRequestProperty("Connection", "close");
            connection.setRequestProperty("X-Forwarded-Host", URI.create(origin).getHost());
            connection.setRequestProperty("X-Forwarded-Proto", "https");
            connection.setRequestProperty("X-Forwarded-Port", "443");
            for (String name : HEADERS) {
                String value = request.path(name).asText();
                if (!value.isEmpty() && value.length() <= 8192 && value.chars().noneMatch(Character::isISOControl))
                    connection.setRequestProperty(name, value);
            }
            if (method.equals("POST")) {
                connection.setDoOutput(true);
                connection.setFixedLengthStreamingMode(body.length);
                try (var output = connection.getOutputStream()) { output.write(body); }
            }
            int status = connection.getResponseCode();
            String encoding = connection.getHeaderField("Content-Encoding");
            byte[] data = new byte[0];
            if (!method.equals("HEAD") && status != 204 && status != 304) {
                if (encoding != null && !encoding.equalsIgnoreCase("identity"))
                    throw new IOException("El servicio debe admitir respuestas HTTP sin compresión.");
                var stream = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
                if (stream != null) {
                    try (stream) { data = readResponse(stream, deadline); }
                }
            }
            var cookies = new ArrayList<String>();
            connection.getHeaderFields().forEach((name, values) -> {
                if ("Set-Cookie".equalsIgnoreCase(name))
                    for (String value : values) if (cookies.size() < 16 && value.length() <= 4096) cookies.add(value);
            });
            return Map.of("status", status, "body", Base64.getEncoder().encodeToString(data),
                "contentType", Objects.toString(connection.getContentType(), ""),
                "location", redirect(connection.getHeaderField("Location"), origin, port, local), "cookies", cookies);
        } finally {
            if (connection != null) connection.disconnect();
            try { session.delPortForwardingL("127.0.0.1", local); } catch (Exception ignored) { }
        }
    }

    private static byte[] readResponse(InputStream stream, long deadline) throws IOException {
        var output = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        while (System.nanoTime() < deadline) {
            int read = stream.read(chunk);
            if (read < 0) return output.toByteArray();
            if (output.size() + read > RESPONSE_LIMIT) throw new IOException("La respuesta supera 1 MiB.");
            output.write(chunk, 0, read);
        }
        throw new IOException("El servicio tardó demasiado en responder.");
    }

    private static boolean validTarget(String path) {
        if (!path.startsWith("/") || path.startsWith("//") || path.length() > 4096 || path.contains("\\")) return false;
        try {
            URI uri = URI.create(path);
            String decoded = uri.getPath();
            return !uri.isAbsolute() && uri.getRawAuthority() == null && uri.getRawFragment() == null
                && decoded != null && !decoded.startsWith("//") && !decoded.contains("\\")
                && decoded.chars().noneMatch(Character::isISOControl);
        } catch (IllegalArgumentException ex) { return false; }
    }

    private static String redirect(String location, String origin, int configured, int tunnel) {
        if (location == null) return "";
        try {
            URI url = URI.create(location);
            if ("http".equalsIgnoreCase(url.getScheme()) && url.getRawUserInfo() == null
                    && ("localhost".equalsIgnoreCase(url.getHost()) || "127.0.0.1".equals(url.getHost()))) {
                int port = url.getPort() == -1 ? 80 : url.getPort();
                if (port == configured || port == tunnel) {
                    String path = url.getRawPath();
                    if (path == null || path.isEmpty()) path = "/";
                    return origin + path + (url.getRawQuery() == null ? "" : "?" + url.getRawQuery())
                        + (url.getRawFragment() == null ? "" : "#" + url.getRawFragment());
                }
            }
        } catch (IllegalArgumentException ignored) { }
        return location;
    }
}
