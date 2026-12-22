package es.aula.examen;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpSession;
import jakarta.websocket.*;
import java.io.IOException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.regex.Pattern;
import java.util.*;
import java.util.concurrent.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.boot.web.servlet.ServletContextInitializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/student/tasks/{task}/local")
public class LocalTerminal {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Map<Session, Agent> AGENTS = new ConcurrentHashMap<>();
    static final String DEFAULT_WORKSPACE = "examen-trabajo";
    private static final int BUFFER_LIMIT = 128 * 1024;
    private static final int ZIP_LIMIT = 8 * 1024 * 1024;
    private static final long PAIR_SECONDS = 180;
    private final Admissions admissions;
    private final TaskCatalog tasks;
    private final String room;
    private final AnalysisSettings analysis;
    private final LocalPreview preview;
    private final Map<String, Map<String, Transcript>> histories = new ConcurrentHashMap<>();
    private final Map<String, Integer> attempts = new ConcurrentHashMap<>();

    LocalTerminal(Admissions admissions, TaskCatalog tasks, AnalysisSettings analysis, LocalPreview preview,
                  @Value("${classrooms.id:principal}") String room) {
        this.admissions = admissions;
        this.tasks = tasks;
        this.room = room;
        this.analysis = analysis;
        this.preview = preview;
        admissions.onRemoval(this::revoke);
    }

    private record Student(String permit, String name) {}

    private Student student(HttpSession session, String task) {
        String permit = (String) session.getAttribute(StudentGate.KEY);
        var active = admissions.active(permit);
        if (active == null) throw failure(HttpStatus.UNAUTHORIZED, "Sesión cerrada.");
        if (!tasks.authorized(permit, task).type().equals("local"))
            throw failure(HttpStatus.NOT_FOUND, "Terminal local no disponible.");
        return new Student(permit, Admissions.normalize(active.name()));
    }

    private List<Agent> candidates(Student student) {
        return AGENTS.values().stream().filter(a -> room.equals(a.room)
            && student.name.equals(a.name)).toList();
    }

    @GetMapping
    Map<String, Object> status(HttpSession session, @PathVariable String task) throws IOException {
        Student student = student(session, task);
        var candidates = candidates(student);
        var options = tasks.localOptions(task);
        return Map.of("detected", candidates.stream().anyMatch(Agent::pending),
            "linked", candidates.stream().anyMatch(a -> student.permit.equals(a.permit)),
            "editor", options.editor(),
            "languages", options.languages(),
            "workspace", options.workspace(),
            "initialFiles", !options.initialZip().isEmpty(),
            "previewPorts", preview.available() ? options.previewPorts() : List.of(),
            "analysis", analysis.get().enabled());
    }

    @PostMapping("/pair")
    synchronized Map<String, Object> pair(HttpSession session, @PathVariable String task,
                                          @RequestBody JsonNode body) throws IOException {
        Student student = student(session, task);
        String code = body.path("code").asText("").strip().toUpperCase(Locale.ROOT);
        if (!code.matches("[A-F0-9]{12}|[A-F0-9]{48}"))
            throw failure(HttpStatus.BAD_REQUEST, "Código de vinculación inválido.");
        if (attempts.getOrDefault(student.permit, 0) >= 8)
            throw failure(HttpStatus.TOO_MANY_REQUESTS, "Límite de intentos de vinculación alcanzado.");
        var options = tasks.localOptions(task);
        var candidates = candidates(student);
        if (candidates.stream().anyMatch(a -> student.permit.equals(a.permit)))
            throw failure(HttpStatus.CONFLICT, "Ya hay un agente vinculado a esta sesión.");
        for (Agent agent : candidates) {
            synchronized (agent) {
                if (agent.pending() && (code.equals(agent.code) || code.equals(agent.ticket))) {
                    agent.history = histories.computeIfAbsent(student.permit, permit -> new ConcurrentHashMap<>());
                    agent.permit = student.permit;
                    agent.code = null;
                    agent.ticket = null;
                    agent.send(Map.of("op", "paired"));
                    attempts.remove(student.permit);
                    return Map.of("linked", true, "editor", options.editor(),
                        "languages", options.languages(), "workspace", options.workspace(), "initialFiles", !options.initialZip().isEmpty(),
                        "previewPorts", preview.available() ? options.previewPorts() : List.of(), "analysis", analysis.get().enabled());
                }
            }
        }
        attempts.merge(student.permit, 1, Integer::sum);
        throw failure(HttpStatus.BAD_REQUEST, "El código no coincide o ha caducado.");
    }

    @PostMapping("/preview")
    Map<String, String> openPreview(HttpSession session, @PathVariable String task, @RequestBody JsonNode body) throws IOException {
        var student = student(session, task);
        var requestedPort = body.path("port");
        int port = requestedPort.isIntegralNumber() && requestedPort.canConvertToInt() ? requestedPort.asInt() : -1;
        if (!tasks.localOptions(task).previewPorts().contains(port))
            throw failure(HttpStatus.FORBIDDEN, "Ese puerto no está autorizado en esta tarea.");
        Agent agent = candidates(student).stream()
            .filter(candidate -> student.permit.equals(candidate.permit) && candidate.webPreview && candidate.socket.isOpen())
            .findFirst().orElseThrow(() -> failure(HttpStatus.CONFLICT, "Vincula una versión actualizada de ExamenConnect."));
        return Map.of("url", preview.open(student.permit, task, port, body.path("path").asText("/"),
            () -> agent.socket.isOpen() && admissions.active(student.permit) != null,
            data -> agent.call(data, 20)));
    }

    @DeleteMapping("/preview")
    void closePreview(HttpSession session, @PathVariable String task) {
        preview.close(student(session, task).permit, task);
    }

    @PostMapping("/prepare")
    Map<String, Boolean> prepare(HttpSession session, @PathVariable String task) throws IOException {
        Student student = student(session, task);
        Agent agent = candidates(student).stream().filter(a -> student.permit.equals(a.permit))
            .findFirst().orElseThrow(() -> failure(HttpStatus.CONFLICT, "Vincula ExamenConnect."));
        prepare(agent, task, tasks.localOptions(task));
        return Map.of("prepared", true);
    }

    @PostMapping("/io")
    Map<String, Object> io(HttpSession session, @PathVariable String task,
                           @RequestBody JsonNode body) throws IOException {
        Student student = student(session, task);
        Agent agent = candidates(student).stream().filter(a -> student.permit.equals(a.permit))
            .findFirst().orElseThrow(() -> failure(HttpStatus.CONFLICT, "Vincula ExamenConnect."));
        String op = body.path("op").asText();
        if ("open".equals(op)) prepare(agent, task, tasks.localOptions(task));
        synchronized (agent) {
            agent.limit();
            if (!student.permit.equals(agent.permit) || !agent.socket.isOpen())
                throw failure(HttpStatus.CONFLICT, "ExamenConnect se ha desconectado.");
            if ("open".equals(op)) {
                if (agent.task != null && !task.equals(agent.task)) agent.send(Map.of("op", "close"));
                agent.task = task;
                agent.generation = UUID.randomUUID().toString();
                agent.output.setLength(0);
                agent.error = "";
                agent.terminal = false;
                agent.send(Map.of("op", op, "generation", agent.generation));
                return Map.of();
            }
            if (!task.equals(agent.task)) return Map.of("open", false, "error", "", "data", "");
            switch (op) {
                case "input" -> {
                    String data = body.path("data").asText();
                    if (data.length() > 16384) throw failure(HttpStatus.BAD_REQUEST, "Entrada demasiado larga.");
                    if (agent.terminal) agent.send(Map.of("op", op, "data", data));
                }
                case "resize" -> {
                    int cols = body.path("cols").asInt(), rows = body.path("rows").asInt();
                    if (cols >= 2 && cols <= 500 && rows >= 2 && rows <= 250)
                        agent.send(Map.of("op", op, "cols", cols, "rows", rows));
                }
                case "close" -> {
                    agent.task = null;
                    agent.terminal = false;
                    agent.output.setLength(0);
                    agent.send(Map.of("op", op));
                }
                case "poll" -> {}
                default -> throw failure(HttpStatus.BAD_REQUEST, "Operación desconocida.");
            }
            String data = agent.output.toString();
            agent.output.setLength(0);
            return Map.of("open", agent.terminal, "data", data, "error", agent.error);
        }
    }

    @PostMapping("/file")
    JsonNode file(HttpSession session, @PathVariable String task, @RequestBody JsonNode body)
        throws IOException {
        var student = student(session, task);
        var options = tasks.localOptions(task);
        if (!options.editor())
            throw failure(HttpStatus.FORBIDDEN, "El editor no está habilitado.");
        String op = body.path("op").asText();
        if (!Set.of("list", "read", "save", "create", "mkdir", "delete", "rename").contains(op))
            throw failure(HttpStatus.BAD_REQUEST, "Operación de archivo no válida.");
        String path = body.path("path").asText();
        if (!validPath(path, op.equals("list")))
            throw failure(HttpStatus.BAD_REQUEST, "Ruta de archivo no válida.");
        String data = body.path("data").asText(), version = body.path("version").asText();
        if (op.equals("rename") && (!validPath(data, false) || data.contains("/")))
            throw failure(HttpStatus.BAD_REQUEST, "Nombre de destino no válido.");
        if (data.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 32 * 1024
            || (!version.isEmpty() && !version.matches("[a-f0-9]{64}")))
            throw failure(HttpStatus.BAD_REQUEST, "Archivo o versión no válidos.");
        var agent = candidates(student).stream().filter(a -> student.permit.equals(a.permit))
            .findFirst().orElseThrow(() -> failure(HttpStatus.CONFLICT, "Vincula ExamenConnect."));
        prepare(agent, task, options);
        return agent.call(Map.of("op", "file", "operation", op, "path", path, "data", data,
            "version", version, "workspace", options.workspace()), 15);
    }

    @PostMapping("/command")
    JsonNode command(HttpSession session, @PathVariable String task, @RequestBody JsonNode body)
        throws IOException {
        var student = student(session, task);
        var options = tasks.localOptions(task);
        String mode = body.path("mode").asText();
        String language = body.path("language").asText();
        String path = body.path("path").asText();
        String data = body.path("data").asText();
        boolean run = mode.equals("run") && options.languages().contains(language);
        boolean inspect = mode.equals("analyze") && analysis.get().enabled()
            && Set.of("bash", "java", "python").contains(language);
        if (!options.editor() || !(run || inspect)) throw failure(HttpStatus.FORBIDDEN, "Operación no habilitada.");
        if (!validPath(path, false) || data.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 32768
            || (run && !language.equals("sql") && !data.isEmpty()))
            throw failure(HttpStatus.BAD_REQUEST, "Código o ruta no válidos.");
        var agent = candidates(student).stream().filter(a -> student.permit.equals(a.permit))
            .findFirst().orElseThrow(() -> failure(HttpStatus.CONFLICT, "Vincula ExamenConnect."));
        prepare(agent, task, options);
        return agent.call(Map.of("op", "command", "mode", mode, "language", language, "path", path, "data", data, "workspace", options.workspace()), 28);
    }

    static boolean validPath(String path, boolean allowEmpty) {
        if (allowEmpty && path.isEmpty()) return true;
        return path.length() <= 240 && Arrays.stream(path.split("/", -1))
            .allMatch(part -> part.matches("[\\p{L}\\p{N}_ -][\\p{L}\\p{N}_. -]{0,100}")
                && !part.isBlank());
    }

    private static final class Transcript {
        private final StringBuilder content = new StringBuilder();
        private boolean truncated;
        synchronized void add(String data) {
            content.append(data);
            if (content.length() > BUFFER_LIMIT) {
                truncated = true;
                content.delete(0, content.length() - BUFFER_LIMIT);
            }
        }
        synchronized String text() {
            return (truncated ? "[Registro truncado]\n" : "") +
                CONTROLS.matcher(content.toString().replace("\r\n", "\n")).replaceAll("");
        }
    }

    private static final Pattern CONTROLS = Pattern.compile(
        "\\x1B(?:\\][^\\x07\\x1B]*(?:\\x07|\\x1B\\\\)|\\[[0-?]*[ -/]*[@-~]|[@-_])|[\\x00-\\x08\\x0B-\\x1F\\x7F]");

    record Evidence(String text, Map<String, byte[]> archives) {}

    Evidence evidence(String permit, List<TaskCatalog.Task> selected, boolean closing) throws IOException {
        var result = new StringBuilder();
        var archives = new LinkedHashMap<String, byte[]>();
        var agent = AGENTS.values().stream().filter(a -> permit.equals(a.permit)).findFirst().orElse(null);
        var history = histories.getOrDefault(permit, Map.of());
        int archiveBytes = 0;
        for (var task : selected) {
            if (!task.type().equals("local")) continue;
            var options = tasks.localOptions(task.id());
            if (options.terminal()) {
                var transcript = history.get(task.id());
                if (transcript == null) {
                    if (closing) return null;
                    throw new IllegalArgumentException("Conecta el terminal de " + task.name() + " antes de enviar.");
                }
                result.append("\n=== Terminal local · ").append(task.name()).append(" ===\n");
                result.append(transcript.text()).append('\n');
            }
            if (!options.script().isBlank() || options.archive()) {
                if (closing) return null;
                if (agent == null) throw new IllegalArgumentException("ExamenConnect no está disponible para recopilar las evidencias.");
            }
            if (!options.initialZip().isEmpty() && agent != null && !closing) prepare(agent, task.id(), options);
            if (!options.script().isBlank()) {
                JsonNode check = agent.call(Map.of("op", "command", "mode", "check", "data", options.script()), 83);
                if (!check.path("exit").isIntegralNumber()) throw new IOException("Respuesta de comprobaciones no válida.");
                result.append("\n=== Comprobaciones · ").append(task.name()).append(" ===\n");
                result.append("Salida:\n").append(check.path("out").asText()).append("\nErrores:\n")
                    .append(check.path("err").asText()).append("\nCódigo de salida: ").append(check.path("exit").asInt())
                    .append('\n');
                if (check.path("truncated").asBoolean()) result.append("[Salida truncada]\n");
            }
            if (options.archive()) {
                byte[] zip = agent.archive(options.workspace());
                archiveBytes += zip.length;
                if (archiveBytes > ZIP_LIMIT) throw new IllegalArgumentException("Los archivos de la entrega superan 8 MiB en ZIP.");
                validateArchive(zip);
                archives.put("terminal-local-" + task.id() + "/archivos.zip", zip);
            }
        }
        return new Evidence(result.toString(), archives);
    }

    private static void validateArchive(byte[] bytes) throws IOException {
        long size = 0;
        var seen = new HashSet<String>();
        try (var zip = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(bytes))) {
            byte[] buffer = new byte[8192];
            java.util.zip.ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                String name = entry.getName();
                if (entry.isDirectory()) name = name.substring(0, name.length() - 1);
                if (!validPath(name, false) || !seen.add(name) || seen.size() > 2000)
                    throw new IllegalArgumentException("El ZIP contiene rutas no válidas o demasiadas entradas.");
                for (int count; (count = zip.read(buffer)) != -1;) {
                    size += count;
                    if (size > 50L * 1024 * 1024) throw new IllegalArgumentException("El ZIP supera 50 MiB descomprimido.");
                }
            }
        }
        if (seen.isEmpty() && bytes.length != 22) throw new IllegalArgumentException("ZIP de evidencias no válido.");
    }

    static void validateInitialZip(String encoded) {
        try {
            if (encoded.length() > 174764) throw new IllegalArgumentException("El ZIP inicial admite hasta 128 KiB.");
            byte[] archive = Base64.getDecoder().decode(encoded);
            if (archive.length > 131072) throw new IllegalArgumentException("El ZIP inicial admite hasta 128 KiB.");
            if (archive.length < 4 || archive[0] != 'P' || archive[1] != 'K' || archive[2] != 3 || archive[3] != 4)
                throw new IllegalArgumentException("El ZIP inicial debe contener archivos o carpetas.");
            try (var zip = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(archive))) {
                int count = 0, size = 0;
                var names = new HashSet<String>();
                for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                    String name = entry.getName();
                    if (entry.isDirectory()) name = name.substring(0, name.length() - 1);
                    if (++count > 200 || !validPath(name, false) || !names.add(name))
                        throw new IllegalArgumentException("El ZIP inicial contiene rutas inválidas, repetidas o más de 200 entradas.");
                    size += zip.readNBytes(1048577 - size).length;
                    if (size > 1048576) throw new IllegalArgumentException("El ZIP inicial supera 1 MiB extraído.");
                }
            }
        } catch (IOException e) {
            throw new IllegalArgumentException("El ZIP inicial está dañado.", e);
        }
    }

    private void prepare(Agent agent, String task, Options options) throws IOException {
        if (options.initialZip().isEmpty()) return;
        if (!agent.initialFiles)
            throw failure(HttpStatus.CONFLICT, "Actualiza ExamenConnect para instalar los archivos iniciales.");
        synchronized (agent.prepared) {
            if (agent.prepared.contains(task)) return;
            validateInitialZip(options.initialZip());
            agent.call(Map.of("op", "prepare", "task", task, "workspace", options.workspace(),
                "zip", options.initialZip()), 40);
            agent.prepared.add(task);
        }
    }

    public record Options(boolean editor, Set<String> languages, Boolean terminal, String script, Boolean archive, String workspace, String initialZip, List<Integer> previewPorts) {
        public Options {
            var ports = previewPorts == null ? Collections.<Integer>emptySet() : new LinkedHashSet<>(previewPorts);
            if (ports.size() > 5 || ports.stream().anyMatch(port -> port == null || port < 1 || port > 65535))
                throw new IllegalArgumentException("Autoriza hasta cinco puertos entre 1 y 65535.");
            previewPorts = List.copyOf(ports);
            languages = languages == null ? Set.of() : Set.copyOf(languages);
            terminal = terminal == null || terminal;
            archive = Boolean.TRUE.equals(archive);
            workspace = workspace == null ? "" : workspace.strip();
            if (workspace.startsWith("~/")) workspace = workspace.substring(2);
            if (workspace.isEmpty()) workspace = DEFAULT_WORKSPACE;
            initialZip = initialZip == null ? "" : initialZip;
            if (!validPath(workspace, false))
                throw new IllegalArgumentException("La carpeta debe ser una ruta dentro del directorio personal de Linux.");
            script = script == null ? "" : script.replace("\r\n", "\n");
            if (!Set.of("bash", "python", "java", "sql", "javascript").containsAll(languages))
                throw new IllegalArgumentException("Lenguaje no válido.");
            if (!editor && !languages.isEmpty())
                throw new IllegalArgumentException("Activa el editor para habilitar la ejecución desde archivos.");
            if (!terminal && script.isBlank() && !archive)
                throw new IllegalArgumentException("Selecciona al menos una evidencia.");
            if (script.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 32768 || script.indexOf(0) >= 0)
                throw new IllegalArgumentException("El script debe ser texto de hasta 32 KiB.");
        }
    }

    @RestController
    @RequestMapping("/admin/api/tasks/{task}/local")
    static class OptionsApi {
        private final TaskCatalog tasks;
        OptionsApi(TaskCatalog tasks) { this.tasks = tasks; }
        @GetMapping Options read(@PathVariable String task) throws IOException {
            return tasks.localOptions(task);
        }
        @PutMapping Options write(@PathVariable String task, @RequestBody Options options) throws IOException {
            if (!options.initialZip().isEmpty()) validateInitialZip(options.initialZip());
            return tasks.localOptions(task, options);
        }
    }

    private void revoke(String permit) {
        preview.close(permit, null);
        attempts.remove(permit);
        histories.remove(permit);
        AGENTS.values().stream().filter(a -> permit.equals(a.permit)).forEach(Agent::close);
    }

    static final class Failure extends ResponseStatusException {
        Failure(HttpStatus status, String message) { super(status, message); }
    }

    private static Failure failure(HttpStatus status, String message) {
        return new Failure(status, message);
    }

    private static String token(int size) {
        byte[] bytes = new byte[size];
        RANDOM.nextBytes(bytes);
        return HexFormat.of().withUpperCase().formatHex(bytes);
    }

    @RestController
    @ConditionalOnProperty(name = "classrooms.child", havingValue = "false", matchIfMissing = true)
    static class SocketConfig {
        @Bean
        ServletContextInitializer localTerminalEndpoint() {
            return context -> {
                if (context.getAttribute("jakarta.websocket.server.ServerContainer") == null)
                    new org.apache.tomcat.websocket.server.WsSci().onStartup(Set.of(), context);
            };
        }

        @GetMapping("/api/examen-connect")
        void upgrade(jakarta.servlet.http.HttpServletRequest request,
                     jakarta.servlet.http.HttpServletResponse response)
            throws IOException, DeploymentException {
            if (!"websocket".equalsIgnoreCase(request.getHeader("Upgrade"))
                || request.getHeader("Origin") != null) {
                response.sendError(400);
                return;
            }
            var container = (jakarta.websocket.server.ServerContainer) request.getServletContext()
                .getAttribute("jakarta.websocket.server.ServerContainer");
            var endpoint = jakarta.websocket.server.ServerEndpointConfig.Builder
                .create(AgentEndpoint.class, "/api/examen-connect").build();
            container.upgradeHttpToWebSocket(request, response, endpoint, Map.of());
        }
    }

    public static class AgentEndpoint extends Endpoint {
        @Override public void onOpen(Session socket, EndpointConfig config) {
            socket.setMaxIdleTimeout(Duration.ofMinutes(4).toMillis());
            socket.setMaxTextMessageBufferSize(1550000);
            socket.getAsyncRemote().setSendTimeout(5000);
            Agent agent = new Agent(socket);
            synchronized (AGENTS) {
                if (AGENTS.size() >= 128) {
                    agent.close();
                    return;
                }
                AGENTS.put(socket, agent);
            }
            socket.addMessageHandler(String.class, agent::receive);
        }

        @Override public void onClose(Session socket, CloseReason reason) { AGENTS.remove(socket); }
        @Override public void onError(Session socket, Throwable error) {
            Agent agent = AGENTS.remove(socket);
            if (agent != null) agent.close();
        }
    }

    private static class Agent {
        final Session socket;
        final StringBuilder output = new StringBuilder();
        volatile String room, name, permit;
        String task, generation, code, ticket, error = "";
        Map<String, Transcript> history = Map.of();
        String archiveId;
        boolean customWorkspace, initialFiles, webPreview;
        final Set<String> prepared = new HashSet<>();
        java.io.ByteArrayOutputStream archiveBytes;
        final Set<String> previewPending = ConcurrentHashMap.newKeySet();
        final Map<String, CompletableFuture<JsonNode>> pending = new ConcurrentHashMap<>();
        volatile long deadline;
        long rateWindow;
        int messages;
        boolean terminal;
        final ArrayDeque<String> outgoing = new ArrayDeque<>();
        boolean sending;

        Agent(Session socket) { this.socket = socket; }
        boolean pending() { return permit == null && System.nanoTime() < deadline && socket.isOpen(); }

        void limit() {
            long now = System.nanoTime();
            if (now - rateWindow >= TimeUnit.SECONDS.toNanos(1)) {
                rateWindow = now;
                messages = 0;
            }
            if (++messages > 100) throw failure(HttpStatus.TOO_MANY_REQUESTS, "Terminal saturado.");
        }

        synchronized void receive(String payload) {
            try {
                limit();
                var message = JSON.readTree(payload);
                String op = message.path("op").asText();
                if (room == null && "hello".equals(op)) {
                    String requestedRoom = message.path("room").asText();
                    String studentName = Admissions.normalize(message.path("name").asText());
                    if (!requestedRoom.matches("[a-z][a-z0-9-]{0,39}") || studentName.isEmpty()
                        || studentName.length() > 100 || studentName.chars().anyMatch(Character::isISOControl)) {
                        close();
                        return;
                    }
                    customWorkspace = message.path("customWorkspace").asBoolean();
                    initialFiles = message.path("initialFiles").asBoolean();
                    webPreview = message.path("webPreview").asBoolean();
                    code = token(6);
                    ticket = token(24);
                    name = studentName;
                    room = requestedRoom;
                    deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(PAIR_SECONDS);
                    send(Map.of("op", "challenge", "code", code, "ticket", ticket));
                } else if (permit != null && op.equals("chunk")) {
                    if (archiveId != null && archiveId.equals(message.path("id").asText())) {
                        byte[] bytes = Base64.getDecoder().decode(message.path("data").asText());
                        if (bytes.length > 32768 || archiveBytes.size() + bytes.length > ZIP_LIMIT) {
                            close();
                            return;
                        }
                        archiveBytes.write(bytes);
                    }
                } else if (permit != null && op.equals("response")) {
                    var request = pending.get(message.path("id").asText());
                    if (request != null) request.complete(message);
                } else if (permit != null && task != null && Objects.equals(generation, message.path("generation").asText())) {
                    switch (op) {
                        case "output" -> {
                            String data = message.path("data").asText();
                            output.append(data);
                            var recorded = history.get(task);
                            if (recorded != null) recorded.add(data);
                            if (output.length() > BUFFER_LIMIT) output.delete(0, output.length() - BUFFER_LIMIT);
                        }
                        case "opened" -> {
                            terminal = true;
                            history.computeIfAbsent(task, key -> new Transcript());
                        }
                        case "closed" -> terminal = false;
                        case "error" -> {
                            terminal = false;
                            String reason = message.path("message").asText();
                            error = reason.substring(0, Math.min(300, reason.length()));
                        }
                        default -> {}
                    }
                }
            } catch (Exception e) {
                close();
            }
        }

        JsonNode call(Map<String, String> data, int timeout) throws IOException {
            return call(data, UUID.randomUUID().toString(), timeout);
        }

        byte[] archive(String workspace) throws IOException {
            String id = UUID.randomUUID().toString();
            synchronized (this) {
                if (archiveId != null) throw failure(HttpStatus.CONFLICT, "Ya se está preparando un ZIP.");
                archiveId = id;
                archiveBytes = new java.io.ByteArrayOutputStream();
            }
            try {
                call(Map.of("op", "archive", "workspace", workspace), id, 45);
                synchronized (this) { return archiveBytes.toByteArray(); }
            } finally {
                synchronized (this) { archiveId = null; archiveBytes = null; }
            }
        }

        private JsonNode call(Map<String, String> data, String id, int timeout) throws IOException {
            var response = new CompletableFuture<JsonNode>();
            try {
                synchronized (this) {
                    limit();
                    String workspace = data.get("workspace");
                    if (!customWorkspace && workspace != null && !DEFAULT_WORKSPACE.equals(workspace))
                        throw failure(HttpStatus.CONFLICT, "Actualiza ExamenConnect para usar la carpeta configurada.");
                    boolean web = "http-preview".equals(data.get("op"));
                    if (web ? previewPending.size() >= 6 : pending.size() - previewPending.size() >= 2)
                        throw failure(HttpStatus.TOO_MANY_REQUESTS, "Espera a que termine la operación anterior.");
                    if (web) previewPending.add(id);
                    pending.put(id, response);
                    var request = new HashMap<>(data);
                    request.put("id", id);
                    send(request);
                }
                JsonNode result = response.get(timeout, TimeUnit.SECONDS);
                if (result.has("error")) throw failure(HttpStatus.CONFLICT, result.path("error").asText());
                return result.path("result");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("Operación interrumpida.", e);
            } catch (CancellationException | ExecutionException | TimeoutException e) {
                throw failure(HttpStatus.GATEWAY_TIMEOUT, "ExamenConnect no respondió a tiempo.");
            } finally {
                pending.remove(id);
                previewPending.remove(id);
            }
        }

        synchronized void send(Map<String, ?> message) throws IOException {
            if (outgoing.size() >= 64) {
                close();
                throw new IOException("ExamenConnect saturado.");
            }
            outgoing.add(JSON.writeValueAsString(message));
            if (!sending) sendNext();
        }

        private synchronized void sendNext() {
            if (outgoing.isEmpty() || !socket.isOpen()) {
                sending = false;
                return;
            }
            sending = true;
            socket.getAsyncRemote().sendText(outgoing.remove(), result -> {
                if (result.isOK()) sendNext();
                else close();
            });
        }

        void close() {
            pending.values().forEach(future -> future.cancel(false));
            try { socket.close(); } catch (IOException ignored) {}
        }
    }
}
