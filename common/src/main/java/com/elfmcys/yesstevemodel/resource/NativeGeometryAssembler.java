package com.elfmcys.yesstevemodel.resource;

import com.elfmcys.yesstevemodel.client.nativecpu.NativeGeometry;
import com.elfmcys.yesstevemodel.client.nativecpu.NativeModelBridge;
import com.elfmcys.yesstevemodel.geckolib3.geo.render.built.GeoBone;
import com.elfmcys.yesstevemodel.geckolib3.geo.render.built.GeoModel;
import com.elfmcys.yesstevemodel.model.ModelLoadCheckpoint;
import com.elfmcys.yesstevemodel.model.cache.DecompressionBudget;
import com.elfmcys.yesstevemodel.model.cache.ModelBakeCache;
import com.elfmcys.yesstevemodel.resource.models.GeometryDescription;
import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;
import java.util.*;

/** Adapts flat source geometry to native baking and the existing public Java model API. */
final class NativeGeometryAssembler {
    static GeoModel build(RawYsmModel.RawGeometry raw, GeometryDescription context, int textures,
                          TranslucencyScanner scanner, boolean allCutout, ModelBakeCache.Geometry previous,
                          ModelBakeCache.Geometry next) {
        int faces = 0, cubes = 0;
        for (var bone : raw.bones) for (var cube : bone.cubes) { cubes++; faces = Math.addExact(faces, cube.faceCount()); }
        long bytes = faces * 23L * 4 * 3 + raw.bones.size() * 256L + cubes * 16L;
        var budget = DecompressionBudget.shared();
        if (bytes > budget.limits().modelBytes()) return null;
        try (var lease = budget.tryReserve(bytes)) {
            if (lease == null) return null;
            // Cache hits already own the per-face flags and cube culling decisions.
            // Only a new native bake needs another full-model face buffer.
            float[] packed = previous == null ? new float[Math.multiplyExact(faces, 23)] : null;
            int[] boneCubes = new int[raw.bones.size()], cubeFaces = new int[cubes];
            int ci = 0, offset = 0;
            for (int i = 0; i < raw.bones.size(); i++) {
                var bone = raw.bones.get(i); boneCubes[i] = bone.cubes.size();
                for (var cube : bone.cubes) {
                    cubeFaces[ci++] = cube.faceCount();
                    if (packed == null) continue;
                    if (cube.packedFaces != null) {
                        System.arraycopy(cube.packedFaces, 0, packed, offset, cube.packedFaces.length);
                        offset += cube.packedFaces.length;
                    } else for (var face : cube.faces) {
                        for (float n : face.normal) packed[offset++] = n;
                        for (int v = 0; v < 4; v++) {
                            for (float p : face.positions[v]) packed[offset++] = p;
                            packed[offset++] = face.u[v]; packed[offset++] = face.v[v];
                        }
                    }
                }
            }
            byte[] flags;
            if (previous != null) flags = previous.faces;
            else if (scanner != null) flags = scanner.scanPacked(packed);
            else { flags = new byte[faces]; Arrays.fill(flags, (byte) TranslucencyScanner.FLAG_VISIBLE); }
            ModelLoadCheckpoint.check();
            byte[] culled = previous != null ? previous.culled : NativeModelBridge.bakeGeometry(boneCubes, cubeFaces, packed, flags, allCutout);
            ModelLoadCheckpoint.check();
            GeoBone[] geoBones = new GeoBone[raw.bones.size()];
            List<GeoModel.BakedBone> baked = new ArrayList<>(geoBones.length);
            Map<String, String> parentNames = new HashMap<>(); Map<String, Integer> names = new HashMap<>();
            ci = 0; int fi = 0;
            for (int i = 0; i < geoBones.length; i++) {
                var rb = raw.bones.get(i); parentNames.put(rb.name, rb.parentName); names.putIfAbsent(rb.name, i);
                geoBones[i] = new GeoBone(rb.name, false, false, false, rb.pivot[0], rb.pivot[1], rb.pivot[2], rb.rotation[0], rb.rotation[1], rb.rotation[2]);
                var bone = new GeoModel.BakedBone(); bone.name = rb.name; bone.glow = rb.name.startsWith("ysmGlow");
                bone.pivotX=rb.pivot[0]; bone.pivotY=rb.pivot[1]; bone.pivotZ=rb.pivot[2];
                bone.rotX=rb.rotation[0]; bone.rotY=rb.rotation[1]; bone.rotZ=rb.rotation[2];
                for (int c = 0; c < boneCubes[i]; c++, ci++) {
                    var cube = new GeoModel.BakedCube(); cube.cullable = culled[ci] != 0;
                    var sourceCube = rb.cubes.get(c);
                    for (int f = 0; f < cubeFaces[ci]; f++, fi++) {
                        if ((flags[fi] & TranslucencyScanner.FLAG_VISIBLE) == 0) continue;
                        var quad = new GeoModel.BakedQuad(); quad.isTranslucent = (flags[fi] & TranslucencyScanner.FLAG_TRANSLUCENT) != 0;
                        float[] sourceFaces = packed != null ? packed : sourceCube.packedFaces;
                        if (sourceFaces != null) {
                            offset = packed != null ? fi * 23 : f * 23;
                            System.arraycopy(sourceFaces, offset, quad.normal, 0, 3);
                            for (int v = 0; v < 4; v++) {
                                System.arraycopy(sourceFaces, offset + 3 + v * 5, quad.positions, v * 3, 3);
                                quad.uvs[v * 2] = sourceFaces[offset + 6 + v * 5]; quad.uvs[v * 2 + 1] = sourceFaces[offset + 7 + v * 5];
                            }
                        } else {
                            var face = sourceCube.faces.get(f);
                            System.arraycopy(face.normal, 0, quad.normal, 0, 3);
                            for (int v = 0; v < 4; v++) {
                                System.arraycopy(face.positions[v], 0, quad.positions, v * 3, 3);
                                quad.uvs[v * 2] = face.u[v]; quad.uvs[v * 2 + 1] = face.v[v];
                            }
                        }
                        cube.quads.add(quad);
                    }
                    if (!cube.quads.isEmpty()) bone.cubes.add(cube);
                }
                baked.add(bone);
            }
            int[] parents = raw.parentIndices != null ? raw.parentIndices : new int[geoBones.length];
            for (int i = 0; i < parents.length; i++) {
                if (raw.parentIndices == null) {
                    String parent = parentNames.get(baked.get(i).name);
                    parents[i] = parent == null || parent.isEmpty() ? -1 : names.getOrDefault(parent, -1);
                }
                baked.get(i).parentIdx = parents[i];
            }
            int[] order = raw.calculationOrder != null ? raw.calculationOrder : BoneHierarchy.calculationOrder(parents);
            for (int i : order) {
                var bone = baked.get(i);
                bone.partMask = raw.partMasks != null ? raw.partMasks[i] : switch (bone.name) {
                    case "LeftArm" -> 1; case "RightArm" -> 2; case "Background" -> 3;
                    default -> bone.parentIdx == -1 ? 0 : baked.get(bone.parentIdx).partMask;
                };
            }
            boolean[] translucent = previous != null ? previous.translucent.clone() : scanner == null ? new boolean[Math.max(1, textures)] : scanner.getResults();
            if (next != null) {
                System.arraycopy(flags, 0, next.faces, 0, flags.length); System.arraycopy(culled, 0, next.culled, 0, culled.length);
                System.arraycopy(parents, 0, next.parents, 0, parents.length);
                for (int i = 0; i < parents.length; i++) next.partMasks[i] = baked.get(i).partMask;
                System.arraycopy(translucent, 0, next.translucent, 0, translucent.length);
            }
            GeoModel mesh = YSMClientMapper.buildMesh(geoBones, parentNames, context, translucent);
            mesh.bakedBones = baked; mesh.nativeGeometry = NativeGeometry.from(baked, order);
            return mesh;
        }
    }
}
