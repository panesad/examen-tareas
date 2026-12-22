package es.aula.connect;

import com.fasterxml.jackson.databind.JsonNode;
import com.jcraft.jsch.ChannelExec;
import com.jcraft.jsch.ChannelSftp;
import com.jcraft.jsch.Session;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

final class RemoteCommands {
    static final Map<String, String> EXTENSIONS = Map.of("bash", ".sh", "python", ".py",
        "java", ".java", "sql", ".sql", "javascript", ".js");

    private RemoteCommands() {}

    static Map<String, Object> run(Session session, JsonNode request) throws Exception {
        String mode = request.path("mode").asText();
        String language = request.path("language").asText();
        String path = request.path("path").asText();
        String text = request.path("data").asText();
        byte[] source = text.getBytes(StandardCharsets.UTF_8);
        if (source.length > 32768) throw new IOException("Código demasiado largo.");
        if (mode.equals("check")) return script(session, source);
        String extension = EXTENSIONS.get(language);
        if (extension == null || !path.endsWith(extension) || !RemoteFiles.valid(path, false))
            throw new IOException("El lenguaje y el archivo no coinciden.");
        String file = file(session, path, request.path("workspace").asText());
        if (mode.equals("analyze")) return analyze(session, language, file, source);
        if (!mode.equals("run")) throw new IOException("Operación desconocida.");
        String command = switch (language) {
            case "bash" -> "bash " + quote(file);
            case "python" -> "python3 " + quote(file);
            case "java" -> "java " + quote(file);
            case "javascript" -> "node " + quote(file);
            case "sql" -> "if command -v mariadb >/dev/null 2>&1; then client=mariadb; else client=mysql; fi; "
                + "\"$client\" --batch < " + (source.length == 0 ? quote(file) : "/dev/stdin");
            default -> throw new IOException("Lenguaje no válido.");
        };
        return exec(session, "cd " + quote(parent(file)) + " && " + command,
            source.length == 0 ? null : source, 12);
    }

    private static String file(Session session, String path, String configured) throws Exception {
        ChannelSftp sftp = sftp(session);
        try {
            String root = RemoteFiles.workspace(sftp, configured, false);
            String file = RemoteFiles.target(sftp, root, path);
            if (!sftp.lstat(file).isReg() || sftp.lstat(file).isLink() || !sftp.realpath(file).equals(file))
                throw new IOException("El archivo no está disponible.");
            return file;
        } finally { sftp.disconnect(); }
    }

    private static Map<String, Object> analyze(Session session, String language, String file, byte[] input)
        throws Exception {
        return switch (language) {
            case "bash" -> exec(session, "bash -n", input, 8);
            case "python" -> exec(session, "python3 -c "
                + quote("import ast,sys; ast.parse(sys.stdin.read())"), input, 8);
            case "java" -> {
                String filename = file.substring(file.lastIndexOf('/') + 1);
                String command = "d=$(mktemp -d) || exit 1; trap 'rm -rf -- \"$d\"' EXIT; "
                    + "f=\"$d/\""+quote(filename)+"; cat > \"$f\" && "
                    + "javac -proc:none -classpath \"$d\" -d \"$d\" \"$f\"";
                yield exec(session, "bash -c " + quote(command), input, 12);
            }
            default -> throw new IOException("Análisis remoto no disponible para este lenguaje.");
        };
    }

    private static Map<String, Object> script(Session session, byte[] source) throws Exception {
        if (source.length == 0) throw new IOException("No hay script de comprobaciones.");
        var temp = exec(session, "mktemp -d /tmp/examen-check.XXXXXXXXXX", null, 5);
        String directory = temp.get("out").toString().strip();
        if (!directory.matches("/tmp/examen-check\\.[A-Za-z0-9]{10}"))
            throw new IOException("No se pudo crear el directorio temporal de comprobaciones.");
        String path = directory + "/" + UUID.randomUUID() + ".sh";
        try {
            var sftp = sftp(session);
            try {
                sftp.put(new ByteArrayInputStream(source), path);
                sftp.chmod(0600, path);
            } finally { sftp.disconnect(); }
            return exec(session, "bash " + quote(path), null, 60);
        } finally {
            exec(session, "rm -f -- "+quote(path)+"; rmdir -- "+quote(directory), null, 5);
        }
    }

    private static ChannelSftp sftp(Session session) throws Exception {
        ChannelSftp sftp = (ChannelSftp) session.openChannel("sftp");
        try {
            sftp.connect(8000);
            return sftp;
        } catch (Exception e) {
            sftp.disconnect();
            throw e;
        }
    }

    private static String parent(String path) { return path.substring(0, path.lastIndexOf('/')); }
    private static String quote(String text) { return "'" + text.replace("'", "'\"'\"'") + "'"; }

    private static Map<String, Object> exec(Session session, String command, byte[] input, int seconds)
        throws Exception {
        ChannelExec channel = (ChannelExec) session.openChannel("exec");
        var stdout = new Limited();
        var stderr = new Limited();
        channel.setCommand(command);
        channel.setInputStream(input == null ? InputStream.nullInputStream() : new ByteArrayInputStream(input));
        channel.setOutputStream(stdout);
        channel.setErrStream(stderr);
        try {
            channel.connect(8000);
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
            while (!channel.isClosed() && System.nanoTime() < deadline) Thread.sleep(50);
            if (!channel.isClosed()) throw new IOException("Tiempo máximo de ejecución superado.");
            if (channel.getExitStatus() < 0) throw new IOException("La conexión SSH se ha interrumpido.");
            return Map.of("out", stdout.text(), "err", stderr.text(), "exit", channel.getExitStatus(),
                "truncated", stdout.truncated || stderr.truncated);
        } finally { channel.disconnect(); }
    }

    private static final class Limited extends OutputStream {
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private boolean truncated;
        @Override public synchronized void write(int value) {
            if (bytes.size() < 8192) bytes.write(value);
            else truncated = true;
        }
        @Override public synchronized void write(byte[] buffer, int offset, int count) {
            int length = Math.min(count, 8192 - bytes.size());
            bytes.write(buffer, offset, length);
            truncated |= length < count;
        }
        synchronized String text() { return bytes.toString(StandardCharsets.UTF_8); }
    }
}
