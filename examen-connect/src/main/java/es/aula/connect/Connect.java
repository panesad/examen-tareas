package es.aula.connect;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jcraft.jsch.*;
import javax.swing.*;
import java.awt.*;
import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Duration;
import java.util.Arrays;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.*;
import java.util.prefs.Preferences;

public final class Connect {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Path HOME = Path.of(System.getProperty("user.home"), ".examen-connect");
    private static final int TIMEOUT = 10000;
    private static FileChannel lockFile;

    private final JFrame window = new JFrame("ExamenConnect");
    private final Preferences preferences = Preferences.userNodeForPackage(Connect.class);
    private final JTextField aula = field("aula", "https://examen.appanes.es/");
    private final JTextField name = field("name", "");
    private final JTextField host = field("host", "");
    private final JTextField port = field("port", "22");
    private final JTextField user = field("user", "");
    private final JTextField seb = field("seb", "");
    private final JPasswordField password = new JPasswordField(24);
    private final JLabel relay = new JLabel("Servidor de exámenes desconectado");
    private final JLabel pairing = new JLabel("Sesión sin vincular");
    private final JLabel ssh = new JLabel("SSH sin probar");
    private final JLabel message = new JLabel(" ");
    private final JTextField code = new JTextField(14);
    private final ThreadPoolExecutor operations = new ThreadPoolExecutor(1, 1, 0,
        TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(128));
    private final ThreadPoolExecutor requests = new ThreadPoolExecutor(1, 2, 30,
        TimeUnit.SECONDS, new ArrayBlockingQueue<>(2));
    private final ThreadPoolExecutor previewRequests = new ThreadPoolExecutor(3, 3, 0,
        TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(3));
    private final ScheduledExecutorService heartbeat = Executors.newSingleThreadScheduledExecutor();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private volatile Connection connection;

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try {
                Files.createDirectories(HOME);
                lockFile = FileChannel.open(HOME.resolve("instance.lock"),
                    StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                if (lockFile.tryLock() == null) {
                    JOptionPane.showMessageDialog(null, "ExamenConnect ya está abierto.");
                    return;
                }
                new Connect().show();
            } catch (Exception e) {
                JOptionPane.showMessageDialog(null, "No se pudo iniciar ExamenConnect.");
            }
        });
    }

    private JTextField field(String key, String fallback) {
        return new JTextField(preferences.get(key, fallback), 28);
    }

    private void show() {
        window.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        JPanel form = new JPanel(new GridLayout(0, 2, 8, 6));
        form.setBorder(BorderFactory.createEmptyBorder(15, 15, 15, 15));
        row(form, "Dirección del aula HTTPS", aula);
        row(form, "Nombre en el aula", name);
        row(form, "Máquina Linux", host);
        row(form, "Puerto SSH", port);
        row(form, "Usuario SSH", user);
        row(form, "Contraseña SSH", password);
        row(form, "Archivo .seb", seb);
        button(form, "Seleccionar archivo .seb", this::choose);
        button(form, "Probar conexión SSH", () -> start("test"));
        button(form, "Abrir aula de exámenes", () -> start("browser"));
        button(form, "Iniciar con Safe Exam Browser", () -> start("seb"));
        button(form, "Vincular mediante código temporal", () -> start("code"));
        button(form, "Desconectar", this::disconnect);
        button(form, "Cerrar aplicación", () -> System.exit(0));
        code.setEditable(false);
        row(form, "Código temporal", code);
        form.add(relay);
        form.add(pairing);
        form.add(ssh);
        form.add(message);
        window.setContentPane(form);
        window.pack();
        window.setLocationRelativeTo(null);
        window.setVisible(true);
    }

    private void row(JPanel form, String label, JComponent field) {
        JLabel title = new JLabel(label);
        title.setLabelFor(field);
        form.add(title);
        form.add(field);
    }

    private void button(JPanel form, String text, Runnable action) {
        JButton button = new JButton(text);
        button.addActionListener(event -> action.run());
        form.add(button);
    }

    private void choose() {
        JFileChooser picker = new JFileChooser();
        picker.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter("Configuración SEB", "seb"));
        if (picker.showOpenDialog(window) == JFileChooser.APPROVE_OPTION)
            seb.setText(picker.getSelectedFile().getAbsolutePath());
    }

    private record Settings(URI aula, String room, String name, String host, int port, String user,
                            byte[] password, Path seb) {
        URI endpoint() {
            return URI.create("wss://" + aula.getRawAuthority() + "/api/examen-connect");
        }
        URI entry(String ticket) {
            String prefix = room.equals("principal") ? "" : "/aula/" + room;
            return aula.resolve(prefix + "/entry.html#connect=" + ticket);
        }
        void clear() { Arrays.fill(password, (byte) 0); }
    }

    private Settings settings(String action) throws Exception {
        URI site = URI.create(aula.getText().strip());
        if (!"https".equalsIgnoreCase(site.getScheme()) || site.getHost() == null
            || site.getUserInfo() != null || site.getQuery() != null || site.getFragment() != null)
            throw new IllegalArgumentException("Indica la dirección HTTPS del aula.");
        String path = Objects.toString(site.getPath(), "").replaceFirst("/(?:entry\\.html)?$", "");
        String room = path.isEmpty() ? "principal" : path.replaceFirst("^/aula/", "");
        if ((!path.isEmpty() && !path.startsWith("/aula/")) || !room.matches("[a-z][a-z0-9-]{0,39}"))
            throw new IllegalArgumentException("La URL del aula no es válida.");
        int number = Integer.parseInt(port.getText().strip());
        if (number < 1 || number > 65535) throw new IllegalArgumentException("Puerto SSH no válido.");
        if (host.getText().isBlank() || user.getText().isBlank() || name.getText().isBlank())
            throw new IllegalArgumentException("Completa el nombre, la máquina y el usuario SSH.");
        Path config = null;
        if ("seb".equals(action)) {
            config = Path.of(seb.getText());
            if (!Files.isRegularFile(config) || !config.toString().toLowerCase(java.util.Locale.ROOT).endsWith(".seb"))
                throw new IllegalArgumentException("Elige un archivo .seb válido.");
        }
        char[] chars = password.getPassword();
        if (chars.length == 0) throw new IllegalArgumentException("Introduce la contraseña SSH.");
        var utf8 = StandardCharsets.UTF_8.encode(java.nio.CharBuffer.wrap(chars));
        Arrays.fill(chars, '\0');
        byte[] secret = new byte[utf8.remaining()];
        utf8.get(secret);
        if (utf8.hasArray()) Arrays.fill(utf8.array(), (byte) 0);
        preferences.put("aula", site.toString());
        preferences.put("name", name.getText().strip());
        preferences.put("host", host.getText().strip());
        preferences.put("port", String.valueOf(number));
        preferences.put("user", user.getText().strip());
        preferences.put("seb", seb.getText());
        return new Settings(site, room, name.getText().strip(), host.getText().strip(),
            number, user.getText().strip(), secret, config);
    }

    private void start(String action) {
        if (connection != null) {
            show(message, "Desconecta primero para iniciar otra conexión.");
            return;
        }
        try {
            Settings settings = settings(action);
            Connection pending = new Connection(settings, action);
            connection = pending;
            show(message, " ");
            show(ssh, "Comprobando SSH…");
            operations.execute(pending::start);
        } catch (Exception e) {
            show(message, e instanceof IllegalArgumentException ? e.getMessage() : "No se pudo leer la configuración.");
        }
    }

    private void disconnect() {
        Connection old = connection;
        if (old != null) old.finish();
        password.setText("");
    }

    private void show(JLabel label, String text) { SwingUtilities.invokeLater(() -> label.setText(text)); }

    private Session authenticate(Settings settings) throws Exception {
        JSch jsch = new JSch();
        Path known = HOME.resolve("known_hosts");
        if (Files.notExists(known)) Files.createFile(known);
        jsch.setKnownHosts(known.toString());
        Session session = jsch.getSession(settings.user(), settings.host(), settings.port());
        session.setConfig("StrictHostKeyChecking", "ask");
        session.setConfig("PreferredAuthentications", "password");
        session.setConfig("ClearAllForwardings", "yes");
        session.setUserInfo(new UserInfo() {
            @Override public String getPassphrase() { return null; }
            @Override public String getPassword() { return null; }
            @Override public boolean promptPassphrase(String prompt) { return false; }
            @Override public boolean promptPassword(String prompt) { return false; }
            @Override public void showMessage(String text) { show(message, text); }
            @Override public boolean promptYesNo(String prompt) {
                // A changed identity requires removing the old key after verifying it independently.
                if (prompt.contains("CHANGED") || !prompt.contains("authenticity")) {
                    show(message, "La identidad SSH ha cambiado. Verifica la clave de la máquina.");
                    return false;
                }
                boolean[] accepted = {false};
                try {
                    SwingUtilities.invokeAndWait(() -> accepted[0] = JOptionPane.showConfirmDialog(window,
                        prompt, "Verificar identidad SSH", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION);
                } catch (Exception ignored) {}
                return accepted[0];
            }
        });
        session.setPassword(settings.password().clone());
        session.setServerAliveInterval(15000);
        session.setServerAliveCountMax(2);
        try {
            session.connect(TIMEOUT);
            return session;
        } catch (Exception e) {
            session.disconnect();
            throw e;
        }
    }

    private final class Connection implements WebSocket.Listener {
        final Settings settings;
        final String action;
        final StringBuilder incoming = new StringBuilder();
        volatile WebSocket socket;
        volatile Session session;
        volatile ChannelShell shell;
        volatile boolean done;
        volatile boolean paired;
        volatile ScheduledFuture<?> pulse;
        volatile String generation;

        Connection(Settings settings, String action) { this.settings = settings; this.action = action; }

        void start() {
            try {
                Session authenticated = authenticate(settings);
                session = authenticated;
                if (done) {
                    authenticated.disconnect();
                    return;
                }
                Channel check = authenticated.openChannel("sftp");
                try { check.connect(TIMEOUT); } finally { check.disconnect(); }
                show(ssh, "SSH disponible");
                if ("test".equals(action)) {
                    show(message, "Prueba SSH correcta.");
                    return;
                }
                socket = http.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(10))
                    .buildAsync(settings.endpoint(), this).get(12, TimeUnit.SECONDS);
                if (done) socket.abort();
            } catch (Exception e) {
                show(message, session == null ? "SSH no disponible. Revisa la máquina y las credenciales." :
                    "No se pudo abrir la sesión o conectar con el aula.");
                finish();
            } finally {
                settings.clear();
                if ("test".equals(action)) finish();
            }
        }

        @Override public void onOpen(WebSocket webSocket) {
            socket = webSocket;
            show(relay, "Conectado al servidor de exámenes");
            send(Map.of("op", "hello", "room", settings.room(), "name", settings.name(), "customWorkspace", true, "initialFiles", true, "webPreview", true));
            webSocket.request(1);
            pulse = heartbeat.scheduleAtFixedRate(() -> {
                if (!paired) {
                    if (System.nanoTime() - started > TimeUnit.SECONDS.toNanos(185)) finish();
                } else send(Map.of("op", "heartbeat"));
            }, 15, 15, TimeUnit.SECONDS);
        }

        private final long started = System.nanoTime();

        @Override public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            incoming.append(data);
            if (incoming.length() > 262144) {
                finish();
                return null;
            }
            if (last) {
                String payload = incoming.toString();
                incoming.setLength(0);
                try { operations.execute(() -> receive(payload)); }
                catch (RejectedExecutionException e) { finish(); }
            }
            webSocket.request(1);
            return null;
        }

        @Override public CompletionStage<?> onClose(WebSocket webSocket, int status, String reason) {
            finish();
            return null;
        }

        @Override public void onError(WebSocket webSocket, Throwable error) { finish(); }

        void receive(String payload) {
            if (done) return;
            try {
                JsonNode request = JSON.readTree(payload);
                String op = request.path("op").asText();
                if (op.equals("challenge") && !paired) {
                    String value = request.path("code").asText();
                    String ticket = request.path("ticket").asText();
                    if (!value.matches("[A-F0-9]{12}") || !ticket.matches("[A-F0-9]{48}")) return;
                    SwingUtilities.invokeLater(() -> code.setText(value));
                    show(pairing, "Pendiente de vincular");
                    if (action.equals("browser")) Desktop.getDesktop().browse(settings.entry(ticket));
                    if (action.equals("seb")) launchSeb(value, ticket);
                    return;
                }
                if (op.equals("paired")) {
                    paired = true;
                    SwingUtilities.invokeLater(() -> code.setText(""));
                    show(pairing, "Vinculado a la sesión web");
                    return;
                }
                if (!paired) return;
                switch (op) {
                    case "open" -> {
                        generation = request.path("generation").asText();
                        openShell();
                    }
                    case "http-preview" -> {
                        try { previewRequests.execute(() -> respond(request)); }
                        catch (RejectedExecutionException e) {
                            send(Map.of("op", "response", "id", request.path("id").asText(),
                                "error", "Vista previa saturada."));
                        }
                    }
                    case "file", "command", "archive", "prepare" -> requests.execute(() -> respond(request));
                    case "close" -> closeShell();
                    case "input" -> {
                        ChannelShell current = shell;
                        String value = request.path("data").asText();
                        if (current != null && value.length() <= 16384) {
                            OutputStream input = current.getOutputStream();
                            input.write(value.getBytes(StandardCharsets.UTF_8));
                            input.flush();
                        }
                    }
                    case "resize" -> {
                        int cols = request.path("cols").asInt(), rows = request.path("rows").asInt();
                        if (shell != null && cols >= 2 && cols <= 500 && rows >= 2 && rows <= 250)
                            shell.setPtySize(cols, rows, 0, 0);
                    }
                    default -> {}
                }
            } catch (Exception e) {
                send(Map.of("op", "error", "message", "No se pudo completar la operación SSH.",
                    "generation", Objects.toString(generation, "")));
                show(message, "No se pudo completar la operación solicitada.");
            }
        }

        void launchSeb(String code, String ticket) throws Exception {
            SwingUtilities.invokeAndWait(() -> JOptionPane.showMessageDialog(window,
                "ExamenConnect intentará vincularse al abrir SEB.\n"
                    + "Código manual de reserva: " + code));
            if (done) return;
            for (String variable : java.util.List.of("ProgramW6432", "ProgramFiles", "ProgramFiles(x86)")) {
                String directory = System.getenv(variable);
                if (directory == null || directory.isBlank()) continue;
                Path sebApplication = Path.of(directory, "SafeExamBrowser", "Application", "SafeExamBrowser.exe");
                if (!Files.isRegularFile(sebApplication)) continue;
                try {
                    // SEB reads the original file and appends the query after the second question mark.
                    new ProcessBuilder(sebApplication.toString(),
                        settings.seb().toAbsolutePath().toUri().toASCIIString() + "??connect=" + ticket)
                        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                        .redirectError(ProcessBuilder.Redirect.DISCARD)
                        .start();
                    return;
                } catch (IOException ignored) {
                    break;
                }
            }
            Desktop.getDesktop().open(settings.seb().toFile());
        }

        void respond(JsonNode request) {
            String id = request.path("id").asText();
            if (!id.matches("[a-f0-9-]{36}")) return;
            try {
                Object result = switch (request.path("op").asText()) {
                    case "file" -> RemoteFiles.execute(session, request);
                    case "http-preview" -> RemoteWebPreview.request(session, request);
                    case "prepare" -> RemoteFiles.prepare(session, request);
                    case "command" -> RemoteCommands.run(session, request);
                    case "archive" -> {
                        byte[] zip = RemoteArchive.create(session, request.path("workspace").asText());
                        for (int offset = 0; offset < zip.length && !done; offset += 24576) {
                            byte[] block = Arrays.copyOfRange(zip, offset, Math.min(zip.length, offset + 24576));
                            send(Map.of("op", "chunk", "id", id, "data", java.util.Base64.getEncoder().encodeToString(block)));
                            Thread.sleep(22);
                        }
                        yield Map.of("completed", true);
                    }
                    default -> throw new IOException("Operación no disponible.");
                };
                send(Map.of("op", "response", "id", id, "result", result));
            } catch (Exception e) {
                send(Map.of("op", "response", "id", id, "error",
                    e instanceof IOException && e.getMessage() != null ? e.getMessage() : "No se pudo acceder al archivo."));
            }
        }

        void openShell() throws Exception {
            closeShell();
            ChannelShell fresh = (ChannelShell) session.openChannel("shell");
            fresh.setPtyType("xterm-256color");
            fresh.setEnv("LANG", "C.UTF-8");
            InputStream stream = fresh.getInputStream();
            shell = fresh;
            try {
                fresh.connect(TIMEOUT);
                if (done) { fresh.disconnect(); return; }
                String channelGeneration = generation;
                send(Map.of("op", "opened", "generation", channelGeneration));
                Thread reader = new Thread(() -> readShell(fresh, stream, channelGeneration), "ExamenConnect SSH");
                reader.setDaemon(true);
                reader.start();
            } catch (Exception e) {
                fresh.disconnect();
                throw e;
            }
        }

        void readShell(ChannelShell source, InputStream stream, String channelGeneration) {
            try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                char[] buffer = new char[2048];
                for (int count; !done && (count = reader.read(buffer)) != -1;) {
                    if (shell != source) break;
                    send(Map.of("op", "output", "data", new String(buffer, 0, count), "generation", channelGeneration));
                    Thread.sleep(22);
                }
            } catch (Exception ignored) {
            } finally {
                if (shell == source) send(Map.of("op", "closed", "generation", channelGeneration));
                source.disconnect();
            }
        }

        synchronized void send(Map<String, ?> data) {
            WebSocket target = socket;
            if (target == null || done) return;
            try {
                target.sendText(JSON.writeValueAsString(data), true).get(5, TimeUnit.SECONDS);
            } catch (Exception e) {
                finish();
            }
        }

        void closeShell() {
            ChannelShell active = shell;
            shell = null;
            if (active != null) active.disconnect();
        }

        synchronized void finish() {
            if (done) return;
            done = true;
            if (pulse != null) pulse.cancel(false);
            if (socket != null) socket.abort();
            closeShell();
            if (session != null) session.disconnect();
            SwingUtilities.invokeLater(() -> {
                if (connection != this) return;
                connection = null;
                code.setText("");
                relay.setText("Servidor de exámenes desconectado");
                pairing.setText("Sesión sin vincular");
                if (!"test".equals(action)) ssh.setText("SSH desconectado");
            });
        }
    }
}
