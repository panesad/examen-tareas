package es.aula.connect;

import com.jcraft.jsch.ChannelSftp;
import com.jcraft.jsch.Session;
import java.io.*;
import java.util.ArrayList;
import java.util.Locale;
import java.util.Set;
import java.util.zip.*;

final class RemoteArchive {
    private static final long FILE_LIMIT = 50L * 1024 * 1024;
    private static final int ZIP_LIMIT = 8 * 1024 * 1024;
    private static final int ENTRY_LIMIT = 2000;
    private static final Set<String> PRIVATE = Set.of("id_rsa", "id_ed25519", "id_ecdsa",
        "id_dsa", "authorized_keys", "known_hosts");

    private long expanded;
    private int entries;

    static byte[] create(Session session, String configured) throws Exception {
        ChannelSftp sftp = (ChannelSftp) session.openChannel("sftp");
        try {
            sftp.connect(8000);
            String workspace = RemoteFiles.workspace(sftp, configured, false);
            var bytes = new ByteArrayOutputStream();
            try (var zip = new ZipOutputStream(new FilterOutputStream(bytes) {
                @Override public void write(int value) throws IOException {
                    if (bytes.size() >= ZIP_LIMIT) throw new IOException("El ZIP supera 8 MiB.");
                    bytes.write(value);
                }
                @Override public void write(byte[] buffer, int offset, int count) throws IOException {
                    if (bytes.size() + count > ZIP_LIMIT) throw new IOException("El ZIP supera 8 MiB.");
                    bytes.write(buffer, offset, count);
                }
            })) {
                new RemoteArchive().collect(sftp, workspace, "", zip, 0);
            }
            return bytes.toByteArray();
        } finally { sftp.disconnect(); }
    }

    private void collect(ChannelSftp sftp, String workspace, String relative, ZipOutputStream zip, int depth)
        throws Exception {
        if (depth > 20) throw new IOException("La carpeta contiene demasiados niveles.");
        String directory = relative.isEmpty() ? workspace : workspace + "/" + relative;
        RemoteFiles.directory(sftp, directory);
        var names = new ArrayList<String>();
        sftp.ls(directory, entry -> {
            String name = entry.getFilename();
            var attrs = entry.getAttrs();
            if (!excluded(name) && !attrs.isLink() && (attrs.isDir() || attrs.isReg())) names.add(name);
            return names.size() > ENTRY_LIMIT ? ChannelSftp.LsEntrySelector.BREAK :
                ChannelSftp.LsEntrySelector.CONTINUE;
        });
        for (String name : names) {
            String path = relative.isEmpty() ? name : relative + "/" + name;
            if (!RemoteFiles.valid(path, false)) throw new IOException("La carpeta contiene un nombre no admitido.");
            if (++entries > ENTRY_LIMIT) throw new IOException("El ZIP admite hasta 2.000 entradas.");
            String remote = workspace + "/" + path;
            var attrs = sftp.lstat(remote);
            if (attrs.isLink() || !(attrs.isDir() || attrs.isReg())) continue;
            if (!sftp.realpath(remote).equals(remote)) throw new IOException("La ruta ha cambiado durante la recopilación.");
            if (attrs.isDir()) {
                zip.putNextEntry(new ZipEntry(path + "/"));
                zip.closeEntry();
                collect(sftp, workspace, path, zip, depth + 1);
            } else {
                if (attrs.getSize() > FILE_LIMIT - expanded) throw new IOException("El ZIP supera 50 MiB descomprimido.");
                zip.putNextEntry(new ZipEntry(path));
                try (var stream = sftp.get(remote)) {
                    byte[] buffer = new byte[8192];
                    for (int count; (count = stream.read(buffer)) != -1;) {
                        expanded += count;
                        if (expanded > FILE_LIMIT) throw new IOException("El ZIP supera 50 MiB descomprimido.");
                        zip.write(buffer, 0, count);
                    }
                }
                zip.closeEntry();
            }
        }
    }

    private static boolean excluded(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.startsWith(".") || PRIVATE.contains(lower) || lower.endsWith(".pem")
            || lower.endsWith(".key") || lower.endsWith(".p12") || lower.endsWith(".pfx");
    }
}
