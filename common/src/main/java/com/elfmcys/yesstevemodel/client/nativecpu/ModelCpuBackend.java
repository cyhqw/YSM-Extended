package com.elfmcys.yesstevemodel.client.nativecpu;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.config.GeneralConfig;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/** Referenced only by client assembly/rendering; dedicated servers never initialize the library. */
public final class ModelCpuBackend {
    private ModelCpuBackend() {}

    public static boolean available() {
        if (GeneralConfig.MODEL_CPU_BACKEND != null && "java".equals(GeneralConfig.MODEL_CPU_BACKEND.get())) return false;
        return Library.AVAILABLE;
    }

    private static final class Library {
        static final boolean AVAILABLE = load();
        private static boolean load() {
            String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
            String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
            String platform = os.startsWith("windows") ? "windows-x86_64" : os.equals("linux") ? "linux-x86_64" : null;
            if (platform == null || !(arch.equals("amd64") || arch.equals("x86_64"))) {
                return fallback("unsupported platform " + os + "/" + arch);
            }
            String file = platform.startsWith("windows") ? "ysm_model.dll" : "libysm_model.so";
            try (var source = ModelCpuBackend.class.getResourceAsStream("/model-cpu/" + platform + "/" + file)) {
                if (source == null) return fallback("library missing for " + platform);
                Path directory = Files.createTempDirectory("ysm-model-cpu-");
                directory.toFile().deleteOnExit();
                Path library = directory.resolve(file);
                Files.copy(source, library);
                library.toFile().deleteOnExit();
                System.load(library.toAbsolutePath().toString());
                int abi = NativeModelBridge.abiVersion();
                if (abi != 4) return fallback("ABI mismatch: expected 4, received " + abi);
                YesSteveModel.LOGGER.info("[YSM CPU] Rust backend loaded ({})", platform);
                return true;
            } catch (IOException | LinkageError | SecurityException | IllegalCallerException error) {
                return fallback(error.toString());
            }
        }

        private static boolean fallback(String reason) {
            YesSteveModel.LOGGER.info("[YSM CPU] Using Java: {}", reason);
            return false;
        }
    }
}
