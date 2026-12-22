package es.aula.examen;

import java.io.*;
import java.util.Map;
import java.util.zip.*;

final class LocalDelivery {
    private LocalDelivery() {}

    static byte[] merge(byte[] linux, Map<String, byte[]> archives) throws IOException {
        if (archives.isEmpty()) return linux;
        var buffer = new ByteArrayOutputStream();
        try (var output = new ZipOutputStream(buffer)) {
            if (linux != null) {
                try (var input = new ZipInputStream(new ByteArrayInputStream(linux))) {
                    for (ZipEntry entry; (entry = input.getNextEntry()) != null;) {
                        output.putNextEntry(new ZipEntry(entry.getName()));
                        input.transferTo(output);
                        output.closeEntry();
                    }
                }
            }
            for (var archive : archives.entrySet()) {
                output.putNextEntry(new ZipEntry(archive.getKey()));
                output.write(archive.getValue());
                output.closeEntry();
            }
        }
        return buffer.toByteArray();
    }
}
