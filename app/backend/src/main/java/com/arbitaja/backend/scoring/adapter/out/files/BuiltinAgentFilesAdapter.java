package com.arbitaja.backend.scoring.adapter.out.files;

import com.arbitaja.backend.common.config.UnsafeConfigurationException;
import com.arbitaja.backend.scoring.core.domain.model.builtin.BuiltinAgentProperties;
import com.arbitaja.backend.scoring.core.port.out.builtin.BuiltinAgentFilesPort;
import lombok.NonNull;
import lombok.extern.log4j.Log4j2;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The built-in agent's folders under {@code BUILTIN_AGENT_DIR} (spec 0042): {@code keys/} and {@code config/}
 * (with {@code secrets/}, {@code trusted/}, {@code forget/}) written here, {@code state/} only read. The same
 * paths are mounted in the agent's container. Files are mode 0600 and replaced by rename, so the agent reads
 * either the old file or the new one. When the agent is on, the backend refuses to start without write access
 * (decisions/0019.*).
 */
@Component
@Log4j2
public class BuiltinAgentFilesAdapter implements BuiltinAgentFilesPort {

    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]{0,127}");
    private static final ObjectMapper JSON = JsonMapper.builder().enable(SerializationFeature.INDENT_OUTPUT).build();

    private final Path root;

    public BuiltinAgentFilesAdapter(BuiltinAgentProperties properties,
                                    @Value("${app.builtin-agent.dir:/run/arbitaja-agent}") String dir) {
        this.root = Path.of(dir).toAbsolutePath().normalize();
        if (properties.enabled()) {
            assertWritable();
        }
    }

    private void assertWritable() {
        for (Area area : new Area[]{Area.KEYS, Area.CONFIG, Area.SECRETS, Area.TRUSTED, Area.FORGET}) {
            Path folder = folder(area);
            try {
                Files.createDirectories(folder);
                makePrivate(folder);
                Path probe = folder.resolve(".probe-" + UUID.randomUUID());
                Files.writeString(probe, "");
                Files.delete(probe);
            } catch (IOException | UnsupportedOperationException e) {
                throw new UnsafeConfigurationException("BUILTIN_AGENT_DIR",
                    "the backend can't write to " + folder + " (" + e.getClass().getSimpleName() + ").",
                    "Mount the agent-keys volume at " + folder(Area.KEYS) + " and the agent-config volume at "
                        + folder(Area.CONFIG) + ", writable by the backend's user, or set BUILTIN_AGENT_ENABLED=false.");
            }
        }
    }

    /** Only the backend's user (and the agent, as root) may open the folder, never the user scripts run as. */
    private static void makePrivate(Path folder) {
        try {
            Files.setPosixFilePermissions(folder, PosixFilePermissions.fromString("rwx------"));
        } catch (IOException | UnsupportedOperationException e) {
            log.warn("Built-in agent: couldn't make {} private (mode 0700): {}", folder, e.getMessage());
        }
    }

    @Override
    public void write(@NonNull Area area, @NonNull String name, byte @NonNull [] content) {
        if (area == Area.STATE) {
            throw new IllegalArgumentException("The agent's state is read-only here");
        }
        Path folder = folder(area);
        Path target = file(area, name);
        try {
            Files.createDirectories(folder);
            Path temp = folder.resolve("." + name + ".tmp-" + UUID.randomUUID());
            try {
                Files.createFile(temp, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
            } catch (UnsupportedOperationException e) {
                Files.createFile(temp);
            }
            try {
                Files.write(temp, content, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
                try {
                    Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(temp);
            }
        } catch (FileAlreadyExistsException e) {
            throw new UncheckedIOException("Temporary file collision writing " + area + "/" + name, e);
        } catch (IOException e) {
            throw new UncheckedIOException("Couldn't write the built-in agent's " + area + "/" + name, e);
        }
    }

    @Override
    public void writeConfig(@NonNull Map<String, Object> config) {
        byte[] json = JSON.writeValueAsBytes(config);
        boolean same = read(Area.CONFIG, "config.json").map(old -> Arrays.equals(old, json)).orElse(false);
        if (!same) {
            write(Area.CONFIG, "config.json", json);
            log.info("Built-in agent: configuration written");
        }
    }

    @Override
    public Optional<byte[]> read(@NonNull Area area, @NonNull String name) {
        try {
            return Optional.of(Files.readAllBytes(file(area, name)));
        } catch (NoSuchFileException e) {
            return Optional.empty();
        } catch (IOException e) {
            if (area == Area.KEYS) {
                // An unreadable file can contain a working key. Retry without revoking it.
                throw new UncheckedIOException(e);
            }
            log.warn("Built-in agent: couldn't read {}/{}: {}", area, name, e.getMessage());
            return Optional.empty();
        }
    }

    @Override
    public List<String> list(@NonNull Area area) {
        Path folder = folder(area);
        if (!Files.isDirectory(folder)) {
            return List.of();
        }
        try (Stream<Path> paths = Files.list(folder)) {
            return paths.filter(Files::isRegularFile)
                .map(path -> path.getFileName().toString())
                .filter(name -> NAME.matcher(name).matches())
                .filter(name -> area != Area.CONFIG || !name.equals("config.json"))
                .sorted()
                .toList();
        } catch (IOException e) {
            throw new UncheckedIOException("Couldn't list the built-in agent's " + area, e);
        }
    }

    @Override
    public void delete(@NonNull Area area, @NonNull String name) {
        if (area == Area.STATE) {
            throw new IllegalArgumentException("The agent's state is read-only here");
        }
        try {
            Files.deleteIfExists(file(area, name));
        } catch (IOException e) {
            throw new UncheckedIOException("Couldn't delete the built-in agent's " + area + "/" + name, e);
        }
    }

    @Override
    public Optional<Instant> modifiedAt(@NonNull Area area, @NonNull String name) {
        try {
            return Optional.of(Files.getLastModifiedTime(file(area, name)).toInstant());
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    @Override
    public String agentPath(@NonNull Area area, @NonNull String name) {
        return name.isEmpty() ? folder(area).toString() : file(area, name).toString();
    }

    private Path folder(Area area) {
        return switch (area) {
            case KEYS -> root.resolve("keys");
            case CONFIG -> root.resolve("config");
            case SECRETS -> root.resolve("config").resolve("secrets");
            case TRUSTED -> root.resolve("config").resolve("trusted");
            case FORGET -> root.resolve("config").resolve("forget");
            case STATE -> root.resolve("state");
        };
    }

    /** Only a plain generated name: never a path, never a dot file. */
    private Path file(Area area, String name) {
        if (!NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("Not a file name of the built-in agent: " + name);
        }
        return folder(area).resolve(name);
    }
}
