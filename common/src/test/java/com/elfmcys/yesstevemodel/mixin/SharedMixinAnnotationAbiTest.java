package com.elfmcys.yesstevemodel.mixin;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SharedMixinAnnotationAbiTest {
    private static final Set<String> SCALAR_INJECTION_POINTS = Set.of(
            "Lorg/spongepowered/asm/mixin/injection/Redirect;",
            "Lorg/spongepowered/asm/mixin/injection/ModifyArg;",
            "Lorg/spongepowered/asm/mixin/injection/ModifyArgs;",
            "Lorg/spongepowered/asm/mixin/injection/ModifyVariable;");

    @Test
    void sharedInjectionPointsRemainReadableByBothLoaderRuntimes() throws Exception {
        int checked = 0;
        for (String config : List.of("yes_steve_model.mixins.json")) {
            try (InputStream input = getClass().getResourceAsStream("/" + config)) {
                assertNotNull(input, config);
                var json = JsonParser.parseReader(new InputStreamReader(input, StandardCharsets.UTF_8)).getAsJsonObject();
                String prefix = json.get("package").getAsString();
                for (String section : List.of("mixins", "client", "server")) {
                    if (!json.has(section)) continue;
                    for (var entry : json.getAsJsonArray(section)) {
                        String name = prefix + "." + entry.getAsString();
                        try (InputStream bytes = getClass().getResourceAsStream("/" + name.replace('.', '/') + ".class")) {
                            assertNotNull(bytes, name);
                            ClassNode type = new ClassNode();
                            new ClassReader(bytes).accept(type, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                            for (var method : type.methods) {
                                if (method.visibleAnnotations == null) continue;
                                for (AnnotationNode annotation : method.visibleAnnotations) {
                                    if (!SCALAR_INJECTION_POINTS.contains(annotation.desc) || annotation.values == null) continue;
                                    for (int i = 0; i < annotation.values.size(); i += 2) {
                                        String key = (String) annotation.values.get(i);
                                        if (!key.equals("at") && !key.equals("slice")) continue;
                                        // Inspect bytecode, not annotation proxies: newer Fabric accepts both forms,
                                        // but NeoForge's bundled MixinExtras 0.5.4 casts these values directly.
                                        assertInstanceOf(AnnotationNode.class, annotation.values.get(i + 1),
                                                name + "." + method.name + " must use the shared scalar " + key + " ABI");
                                        checked++;
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        assertTrue(checked > 0, "The test must inspect real shared injection points");
    }
}
