package com.arbitaja.backend.scoring.core.application.builtin;

import com.arbitaja.backend.scoring.core.port.out.builtin.BuiltinAgentFilesPort;
import lombok.NonNull;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/** The built-in agent's folders in memory, at the paths the container uses. */
class MemoryFiles implements BuiltinAgentFilesPort {

    final Map<String, byte[]> files = new TreeMap<>();
    final Map<String, Instant> modified = new TreeMap<>();
    Map<String, Object> config;

    @Override
    public void write(@NonNull Area area, @NonNull String name, byte @NonNull [] content) {
        files.put(area + "/" + name, content);
        modified.put(area + "/" + name, Instant.EPOCH);
    }

    @Override
    public void writeConfig(@NonNull Map<String, Object> config) {
        this.config = config;
    }

    @Override
    public Optional<byte[]> read(@NonNull Area area, @NonNull String name) {
        return Optional.ofNullable(files.get(area + "/" + name));
    }

    String text(Area area, String name) {
        return read(area, name).map(b -> new String(b, StandardCharsets.UTF_8)).orElse(null);
    }

    @Override
    public List<String> list(@NonNull Area area) {
        List<String> names = new ArrayList<>();
        files.keySet().stream().filter(k -> k.startsWith(area + "/")).forEach(k -> names.add(k.substring(area.name().length() + 1)));
        return names;
    }

    @Override
    public void delete(@NonNull Area area, @NonNull String name) {
        files.remove(area + "/" + name);
    }

    @Override
    public Optional<Instant> modifiedAt(@NonNull Area area, @NonNull String name) {
        return Optional.ofNullable(modified.get(area + "/" + name));
    }

    @Override
    public String agentPath(@NonNull Area area, @NonNull String name) {
        String folder = switch (area) {
            case KEYS -> "/run/arbitaja-agent/keys";
            case CONFIG -> "/run/arbitaja-agent/config";
            case SECRETS -> "/run/arbitaja-agent/config/secrets";
            case TRUSTED -> "/run/arbitaja-agent/config/trusted";
            case FORGET -> "/run/arbitaja-agent/config/forget";
            case STATE -> "/run/arbitaja-agent/state";
        };
        return name.isEmpty() ? folder : folder + "/" + name;
    }
}
