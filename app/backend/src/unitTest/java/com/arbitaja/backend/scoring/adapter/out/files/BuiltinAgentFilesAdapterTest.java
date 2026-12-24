package com.arbitaja.backend.scoring.adapter.out.files;

import com.arbitaja.backend.scoring.core.domain.model.builtin.BuiltinAgentProperties;
import com.arbitaja.backend.scoring.core.port.out.builtin.BuiltinAgentFilesPort.Area;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BuiltinAgentFilesAdapterTest {

    @Test
    void aReadErrorCannotTriggerKeyRecovery(@TempDir Path root) throws IOException {
        var properties = new BuiltinAgentProperties(false, "http://frontend/api/", "scripts", "/tmp", 14);
        var files = new BuiltinAgentFilesAdapter(properties, root.toString());
        assertTrue(files.read(Area.KEYS, "5.key").isEmpty());

        Files.createDirectories(root.resolve("keys/5.key"));
        assertThrows(UncheckedIOException.class, () -> files.read(Area.KEYS, "5.key"));
    }
}
