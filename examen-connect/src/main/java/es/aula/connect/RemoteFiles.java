package es.aula.connect;

import com.fasterxml.jackson.databind.JsonNode;
import com.jcraft.jsch.ChannelSftp;
import com.jcraft.jsch.Session;
import com.jcraft.jsch.SftpException;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

final class RemoteFiles {
    private static final String WORKSPACE = "examen-trabajo";
    private static final int MAX_BYTES = 32 * 1024;

    private RemoteFiles() {}

    static Object execute(Session session, JsonNode request) throws Exception {
        String operation = request.path("operation").asText();
        String path = request.path("path").asText();
        if (!valid(path, operation.equals("list"))) throw new IOException("Ruta no válida.");
        ChannelSftp sftp = (ChannelSftp) session.openChannel("sftp");
        try {
            sftp.connect(10000);
            String workspace = workspace(sftp, request.path("workspace").asText(), true);
            String target = target(sftp, workspace, path);
            return switch (operation) {
                case "list" -> list(sftp, target);
                case "read" -> read(sftp, target);
                case "mkdir" -> {
                    sftp.mkdir(target);
                    yield Map.of();
                }
                case "delete" -> {
                    var item = safeItem(sftp, target);
                    if (item.isDir()) sftp.rmdir(target);
                    else sftp.rm(target);
                    yield Map.of();
                }
                case "rename" -> {
                    var item = safeItem(sftp, target);
                    if (item.isDir())
                        throw new IOException("Renombra los directorios desde el terminal para evitar sobrescrituras.");
                    String name = request.path("data").asText();
                    if (!valid(name, false) || name.contains("/"))
                        throw new IOException("Nombre de destino no válido.");
                    String destination = target.substring(0, target.lastIndexOf('/') + 1) + name;
                    if (target.equals(destination)) yield Map.of();
                    if (sftp.getExtension("hardlink@openssh.com") == null)
                        throw new IOException("El servidor SFTP no admite renombrado sin sobrescritura.");
                    sftp.hardlink(target, destination);
                    sftp.rm(target);
                    yield Map.of();
                }
                case "create", "save" -> save(sftp, target, request, operation.equals("create"));
                default -> throw new IOException("Operación de archivo no válida.");
            };
        } catch (SftpException e) {
            throw new IOException("La máquina Linux rechazó la operación de archivo.");
        } finally {
            sftp.disconnect();
        }
    }

    static Object prepare(Session session, JsonNode request) throws Exception {
        String task = request.path("task").asText();
        String root = request.path("workspace").asText();
        String encoded = request.path("zip").asText();
        if (!task.matches("[a-zA-Z0-9_-]{1,80}") || !valid(root, false) || encoded.length() > 174764)
            throw new IOException("Archivos iniciales no válidos.");
        byte[] archive = Base64.getDecoder().decode(encoded);
        if (archive.length > 131072) throw new IOException("El ZIP inicial admite hasta 128 KiB.");
        var entries = new LinkedHashMap<String, byte[]>();
        int size = 0;
        try (var zip = new java.util.zip.ZipInputStream(new ByteArrayInputStream(archive))) {
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                String name = entry.getName();
                if (entry.isDirectory()) name = name.substring(0, name.length() - 1);
                if (entries.size() >= 200 || !valid(name, false) || entries.containsKey(name))
                    throw new IOException("Ruta no válida en los archivos iniciales.");
                byte[] content = zip.readNBytes(1048577 - size);
                size += content.length;
                if (size > 1048576) throw new IOException("El ZIP inicial supera 1 MiB extraído.");
                entries.put(name, entry.isDirectory() ? null : content);
            }
        }
        if (entries.isEmpty()) throw new IOException("El ZIP inicial está vacío.");
        ChannelSftp sftp = (ChannelSftp) session.openChannel("sftp");
        try {
            sftp.connect(10000);
            String workspace = ensureDirectories(sftp, sftp.realpath("."), root);
            String marker = workspace + "/.examen-tarea-" + task;
            if (existing(sftp, marker) != null) return Map.of("prepared", true);
            for (var entry : entries.entrySet()) {
                String name = entry.getKey();
                if (entry.getValue() == null) ensureDirectories(sftp, workspace, name);
                else {
                    int slash = name.lastIndexOf('/');
                    String folder = slash < 0 ? workspace : ensureDirectories(sftp, workspace, name.substring(0, slash));
                    createMissing(sftp, folder + "/" + name.substring(slash + 1), entry.getValue());
                }
            }
            createMissing(sftp, marker, new byte[0]);
            return Map.of("prepared", true);
        } finally { sftp.disconnect(); }
    }

    private static com.jcraft.jsch.SftpATTRS existing(ChannelSftp sftp, String path) throws Exception {
        try {
            var attrs = sftp.lstat(path);
            if (attrs.isLink()) throw new IOException("Los archivos iniciales no admiten enlaces simbólicos.");
            return attrs;
        } catch (SftpException e) {
            if (e.id != ChannelSftp.SSH_FX_NO_SUCH_FILE) throw e;
            return null;
        }
    }

    private static String ensureDirectories(ChannelSftp sftp, String base, String relative) throws Exception {
        String path = base;
        for (String part : relative.split("/")) {
            path += "/" + part;
            if (existing(sftp, path) == null) sftp.mkdir(path);
            directory(sftp, path);
        }
        return path;
    }

    private static void createMissing(ChannelSftp sftp, String path, byte[] content) throws Exception {
        var attrs = existing(sftp, path);
        if (attrs != null) {
            if (!attrs.isReg()) throw new IOException("Una ruta inicial está ocupada por un directorio.");
            return;
        }
        if (sftp.getExtension("hardlink@openssh.com") == null)
            throw new IOException("El servidor SFTP no admite creación sin sobrescritura.");
        String temporary = path.substring(0, path.lastIndexOf('/') + 1) + ".examen-" + UUID.randomUUID();
        try {
            sftp.put(new ByteArrayInputStream(content), temporary);
            sftp.hardlink(temporary, path);
        } finally {
            try { sftp.rm(temporary); } catch (SftpException ignored) {}
        }
    }

    static String workspace(ChannelSftp sftp, String configured, boolean createDefault) throws Exception {
        String relative = configured.isEmpty() ? WORKSPACE : configured;
        if (!valid(relative, false)) throw new IOException("Carpeta de trabajo no válida.");
        String workspace = target(sftp, sftp.realpath("."), relative);
        try {
            directory(sftp, workspace);
        } catch (SftpException e) {
            if (e.id != ChannelSftp.SSH_FX_NO_SUCH_FILE) throw e;
            if (!createDefault || !relative.equals(WORKSPACE))
                throw new IOException("No existe la carpeta de trabajo ~/" + relative + ".");
            sftp.mkdir(workspace);
            directory(sftp, workspace);
        }
        return workspace;
    }

    static boolean valid(String path, boolean allowEmpty) {
        if (allowEmpty && path.isEmpty()) return true;
        return path.length() <= 240 && Arrays.stream(path.split("/", -1))
            .allMatch(p -> !p.isBlank() && p.matches("[\\p{L}\\p{N}_ -][\\p{L}\\p{N}_. -]{0,100}"));
    }

    static void directory(ChannelSftp sftp, String path) throws Exception {
        var attrs = sftp.lstat(path);
        if (!attrs.isDir() || attrs.isLink() || !sftp.realpath(path).equals(path))
            throw new IOException("La carpeta no es un directorio autorizado.");
    }

    static String target(ChannelSftp sftp, String root, String path) throws Exception {
        if (path.isEmpty()) return root;
        String[] parts = path.split("/");
        String current = root;
        for (int i = 0; i < parts.length - 1; i++) {
            current += "/" + parts[i];
            directory(sftp, current);
        }
        return current + "/" + parts[parts.length - 1];
    }

    private static com.jcraft.jsch.SftpATTRS safeItem(ChannelSftp sftp, String target) throws Exception {
        var attrs = sftp.lstat(target);
        if (attrs.isLink() || !(attrs.isDir() || attrs.isReg()) || !sftp.realpath(target).equals(target))
            throw new IOException("El elemento no es un archivo o directorio autorizado.");
        return attrs;
    }

    private static Object list(ChannelSftp sftp, String folder) throws Exception {
        directory(sftp, folder);
        var entries = new ArrayList<Map<String, Object>>();
        sftp.ls(folder, item -> {
            String name = item.getFilename();
            var attrs = item.getAttrs();
            if (valid(name, false) && !attrs.isLink() && (attrs.isDir() || attrs.isReg()))
                entries.add(Map.of("name", name, "directory", attrs.isDir()));
            return entries.size() >= 200 ? ChannelSftp.LsEntrySelector.BREAK : ChannelSftp.LsEntrySelector.CONTINUE;
        });
        return Map.of("entries", entries, "limited", entries.size() >= 200);
    }

    private static byte[] bytes(ChannelSftp sftp, String file) throws Exception {
        var attrs = sftp.lstat(file);
        if (!attrs.isReg() || attrs.isLink() || attrs.getSize() > MAX_BYTES || !sftp.realpath(file).equals(file))
            throw new IOException("El editor solo admite archivos de texto de hasta 32 KiB.");
        try (var stream = sftp.get(file)) {
            byte[] data = stream.readNBytes(MAX_BYTES + 1);
            if (data.length > MAX_BYTES) throw new IOException("Archivo demasiado grande.");
            return data;
        }
    }

    private static String hash(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private static Object read(ChannelSftp sftp, String file) throws Exception {
        byte[] bytes = bytes(sftp, file);
        try {
            String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
            if (text.indexOf(0) >= 0) throw new IOException("El archivo contiene datos binarios.");
            return Map.of("text", text, "version", hash(bytes));
        } catch (java.nio.charset.CharacterCodingException e) {
            throw new IOException("El archivo debe ser texto UTF-8.");
        }
    }

    private static Object save(ChannelSftp sftp, String path, JsonNode request, boolean create) throws Exception {
        byte[] data = request.path("data").asText().getBytes(StandardCharsets.UTF_8);
        if (data.length > MAX_BYTES) throw new IOException("Máximo 32 KiB.");
        String temporary = path.substring(0, path.lastIndexOf('/') + 1) + ".examen-" + UUID.randomUUID();
        try {
            sftp.put(new ByteArrayInputStream(data), temporary);
            if (create) {
                try {
                    sftp.lstat(path);
                    throw new IOException("Ya existe un archivo con ese nombre.");
                } catch (SftpException e) {
                    if (e.id != ChannelSftp.SSH_FX_NO_SUCH_FILE) throw e;
                }
                if (sftp.getExtension("hardlink@openssh.com") == null)
                    throw new IOException("El servidor SFTP no admite creación sin sobrescritura.");
                sftp.hardlink(temporary, path);
            } else {
                if (!hash(bytes(sftp, path)).equals(request.path("version").asText()))
                    throw new IOException("El archivo cambió en Linux. Revisa los cambios antes de volver a guardar.");
                if (sftp.getExtension("posix-rename@openssh.com") == null)
                    throw new IOException("El servidor SFTP no admite guardado atómico.");
                sftp.chmod(sftp.lstat(path).getPermissions() & 0777, temporary);
                sftp.rename(temporary, path);
            }
            return Map.of("version", hash(data));
        } finally {
            try { sftp.rm(temporary); } catch (SftpException ignored) {}
        }
    }
}
