package org.cryptoqr.linux;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Properties;

final class LinuxPreferences {
    enum Language {
        SYSTEM, DE, EN
    }

    private final Path settingsFile;
    private final Locale systemLocale = Locale.getDefault();
    Language language = Language.SYSTEM;
    Path outputDirectory;
    Path camera;
    boolean light;

    LinuxPreferences(Path home, String xdgConfigHome) {
        Path config = xdgConfigHome == null || xdgConfigHome.isBlank()
                ? home.resolve(".config") : Path.of(xdgConfigHome);
        if (!config.isAbsolute()) config = home.resolve(".config");
        settingsFile = config.resolve("cryptoqr/settings.properties");
        outputDirectory = home.resolve("CryptoQR");
    }

    Locale locale() {
        return switch (language) {
            case DE -> Locale.GERMAN;
            case EN -> Locale.ENGLISH;
            case SYSTEM -> "en".equals(systemLocale.getLanguage()) ? Locale.ENGLISH : Locale.GERMAN;
        };
    }

    void load() throws IOException {
        if (Files.notExists(settingsFile)) return;
        Properties settings = new Properties();
        try (InputStream input = Files.newInputStream(settingsFile)) {
            settings.load(input);
            Language loadedLanguage = Language.valueOf(settings.getProperty("language", "SYSTEM"));
            Path loadedOutput = Path.of(settings.getProperty("output", outputDirectory.toString()));
            String savedCamera = settings.getProperty("camera");
            Path loadedCamera = savedCamera == null ? null : Path.of(savedCamera);
            if (!loadedOutput.isAbsolute() || loadedCamera != null && !loadedCamera.isAbsolute()) {
                throw new IOException("Invalid settings path");
            }
            language = loadedLanguage;
            outputDirectory = loadedOutput;
            camera = loadedCamera;
            light = Boolean.parseBoolean(settings.getProperty("light"));
        } catch (IllegalArgumentException error) {
            throw new IOException("Invalid settings", error);
        }
    }

    void save() throws IOException {
        Properties settings = new Properties();
        settings.setProperty("language", language.name());
        settings.setProperty("output", outputDirectory.toString());
        settings.setProperty("light", Boolean.toString(light));
        if (camera != null) settings.setProperty("camera", camera.toString());
        Path directory = settingsFile.getParent();
        Files.createDirectories(directory);
        Path temporary = Files.createTempFile(directory, "settings-", ".tmp");
        try {
            try (OutputStream output = Files.newOutputStream(temporary)) {
                settings.store(output, "CryptoQR");
            }
            Files.move(temporary, settingsFile, StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
