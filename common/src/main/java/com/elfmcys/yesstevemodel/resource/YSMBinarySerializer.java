package com.elfmcys.yesstevemodel.resource;

import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;
import com.elfmcys.yesstevemodel.security.YSMByteBuf;
import com.elfmcys.yesstevemodel.security.YsmCrypt;
import io.netty.buffer.Unpooled;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.*;

public class YSMBinarySerializer {

    private enum Output { CACHE, NETWORK, STANDALONE }

    public static byte[] encodeV3(RawYsmModel model, String random, long timestamp, String extra) throws Exception {
        try (YSMByteBuf buf = new YSMByteBuf(Unpooled.buffer())) {
            int format = 32;
            buf.writeDword(format);
            writeModern(buf, model, format, Output.STANDALONE);
            buf.writeVarInt(model.footer.version == 65535 ? format : model.footer.version);
            buf.writeVarInt(1);
            buf.writeString(random);
            buf.writeVarLong(timestamp);
            buf.writeString(extra == null ? "" : extra);
            buf.writeString(""); // order_info
            return YsmCrypt.encryptYsmFile(buf.toArray());
        }
    }

    public static YSMByteBuf serialize(RawYsmModel model, int format, boolean writeFooter) {
        return serialize(model, format, writeFooter, Output.NETWORK);
    }

    /** The private cache reader accepts RGBA directly; only public exports need image transcoding. */
    public static YSMByteBuf serializeCache(RawYsmModel model) {
        return serialize(model, 32, true, Output.CACHE);
    }

    private static YSMByteBuf serialize(RawYsmModel model, int format, boolean writeFooter, Output output) {
        YSMByteBuf buf = new YSMByteBuf(Unpooled.buffer());
        if (format >= 16) {
            writeModern(buf, model, format, output);

            if (writeFooter) {
                writeFooter(buf, model); // 这个是服务器模型模型下发的，不是导出.ysm的，两个很像，待分析尝试合并
            }

        } else {
            throw new UnsupportedOperationException();
        }
        return buf;
    }

    private static void writeFooter(YSMByteBuf buf, RawYsmModel model) {
        // 如果没有footer数据（比如纯本地json加载的散件模型）
        if (model.footer == null || model.footer.version == 65535) {
            buf.writeVarInt(65535); // 默认未加密标识版本号
            buf.writeVarInt(0);
            buf.writeVarLong(0L);
            return;
        }

        buf.writeVarInt(model.footer.version);

        buf.writeVarInt(model.footer.unkInt1);

        if (model.footer.unkInt1 != 0) {
            buf.writeString(model.footer.rand != null ? model.footer.rand : "");
        }

        buf.writeVarLong(model.footer.time);

        if (model.footer.unkInt1 != 0) {
            buf.writeString(model.footer.extra != null ? model.footer.extra : "");
            buf.writeVarInt(model.footer.unkInt2);
        }
    }

    private static void writeModern(YSMByteBuf buf, RawYsmModel model, int format, Output output) {
        boolean standalone = output == Output.STANDALONE;
        boolean mergeInstructions = standalone && model.properties.mergeMultilineExpr;
        writeSoundFiles(buf, model.soundFiles, format);
        writeFunctionFiles(buf, model.functionFiles);
        writeLanguageFiles(buf, model.languageFiles);
        if (format < 26) {
            throw new UnsupportedOperationException();
        } else {
            writeSubEntities(buf, model.vehicles, format, output, mergeInstructions);
            writeSubEntities(buf, model.projectiles, format, output, mergeInstructions);
        }
        buf.writeVarInt(1); // unknown

        Map<String, RawYsmModel.RawAnimationFile> mainAnimFiles = model.mainEntity.animationFiles;
        buf.writeVarInt(mainAnimFiles.size());
        for (RawYsmModel.RawAnimationFile animFile : mainAnimFiles.values()) {
            buf.writeVarInt(animFile.animType);
            buf.writeString(animFile.fileHash != null ? animFile.fileHash : "");
            writeAnimationFileContent(buf, animFile, format, standalone, mergeInstructions);
        }

        writeAnimationControllers(buf, model.mainEntity.animationControllerFiles, format, true, mergeInstructions);
        writeTextureFiles(buf, model.mainEntity.textures, output);

        List<RawYsmModel.RawGeometry> geoList = new ArrayList<>();
        if (model.mainEntity.mainModel != null) geoList.add(model.mainEntity.mainModel);
        if (model.mainEntity.armModel != null) geoList.add(model.mainEntity.armModel);
//        RawYsmModel.RawSubEntity arrowEntity = model.projectiles.get("minecraft:arrow");
//        if (arrowEntity != null && arrowEntity.model != null) geoList.add(arrowEntity.model);

        buf.writeVarInt(geoList.size());
        for (RawYsmModel.RawGeometry geo : geoList) {
            buf.writeVarInt(geo.modelType);
            buf.writeString(geo.sha256 != null ? geo.sha256 : "");
            writeGeometry(buf, geo, standalone);
        }

        writeYsmJson(buf, model, format, output);
    }

    private static void writeSubEntities(YSMByteBuf buf, List<RawYsmModel.RawSubEntity> entities, int format,
                                         Output output, boolean mergeInstructions) {
        boolean standalone = output == Output.STANDALONE;
        buf.writeVarInt(entities.size());
        for (RawYsmModel.RawSubEntity sub : entities) {

            if (format <= 26) {
                buf.writeString(sub.matchIds != null && sub.matchIds.length > 0 ? sub.matchIds[0] : "unknown");
            }

            var animations = sub.animationFiles.values();
            if (standalone && animations.size() > 1) animations = List.of(new ArrayList<>(animations).getLast());
            buf.writeVarInt(animations.size());
            for (RawYsmModel.RawAnimationFile animFile : animations) {
                buf.writeString(animFile.fileHash != null ? animFile.fileHash : "");
                writeAnimationFileContent(buf, animFile, format, standalone, mergeInstructions);
            }

            var controllers = sub.animationControllerFiles;
            if (standalone && controllers.size() > 1) {
                var combined = new RawYsmModel.RawAnimationControllerFile();
                for (var file : controllers) combined.controllers.putAll(file.controllers);
                controllers = List.of(combined);
            }
            writeAnimationControllers(buf, controllers, format, false, mergeInstructions);
            writeTexture(buf, sub.textures.values().iterator().next(), output);
            buf.writeString(sub.model != null && sub.model.sha256 != null ? sub.model.sha256 : "");
            writeGeometry(buf, sub.model, standalone);
            if (format > 26) {
                if (sub.matchIds != null && sub.matchIds.length > 0) {
                    buf.writeVarInt(sub.matchIds.length);
                    for (String matchId : sub.matchIds) {
                        buf.writeString(matchId != null ? matchId : "");
                    }
                } else {
                    buf.writeVarInt(0);
                }
            }
        }
    }

    private static void writeGeometry(YSMByteBuf buf, RawYsmModel.RawGeometry geo, boolean standalone) {
        buf.writeVarInt(geo.bones.size());
        for (RawYsmModel.RawBone bone : geo.bones) {
            buf.writeString(bone.parentName != null ? bone.parentName : "");
            buf.writeVarInt(bone.cubes.size());
            for (RawYsmModel.RawCube cube : bone.cubes) {
                buf.writeVarInt(cube.faces.size());
                for (RawYsmModel.RawFace face : cube.faces) {
                    writeVector3D(buf, face.normal);
                    for (int v = 0; v < 4; v++) {
                        writeVector3D(buf, face.positions, v * 3);
                        buf.writeFloat(face.uvs[v * 2]);
                        buf.writeFloat(face.uvs[v * 2 + 1]);
                    }
                }
                writeFlag(buf, standalone, cube.unkInt1);
                writeFlag(buf, standalone, cube.unkInt2);
                writeFlag(buf, standalone, cube.unkInt3);
            }
            buf.writeString(bone.name != null ? bone.name : "");
            writeFlag(buf, standalone, bone.unkPad1);
            writeFlag(buf, standalone, bone.unkPad2);
            writeFlag(buf, standalone, bone.unkPad3);
            writeFlag(buf, standalone, bone.unkPad4);
            writeFlag(buf, standalone, bone.unkPad5);
            writeVector3D(buf, bone.pivot);
            writeVector3D(buf, bone.rotation);
        }
        buf.writeString(geo.identifier != null ? geo.identifier : "");
        buf.writeFloat(geo.textureHeight);
        buf.writeFloat(geo.textureWidth);
        buf.writeFloat(geo.visibleBoundsHeight);
        buf.writeFloat(geo.visibleBoundsWidth);
        buf.writeVarInt(geo.visibleBoundsOffset != null ? geo.visibleBoundsOffset.length : 0);
        if (geo.visibleBoundsOffset != null) {
            for (float v : geo.visibleBoundsOffset) buf.writeFloat(v);
        }
        buf.writeFloat(geo.unkFloat1);
        buf.writeFloat(geo.unkFloat2);
        buf.writeVarInt(0); // hasInfoJsonFlag
        buf.writeVarInt(standalone ? 0 : geo.footerPad1);
        buf.writeVarInt(standalone ? 0 : geo.footerPad2);
        buf.writeVarInt(standalone ? 0 : geo.footerPad3);
    }

    private static void writeFlag(YSMByteBuf buf, boolean standalone, int flag) {
        buf.writeVarInt(standalone && flag != 0 ? 1 : flag);
    }
    private static void writeAnimationFileContent(YSMByteBuf buf, RawYsmModel.RawAnimationFile animFile, int format,
                                                  boolean standalone, boolean mergeInstructions) {
        buf.writeVarInt(animFile.animations.size());
        for (RawYsmModel.RawAnimation anim : animFile.animations.values()) {
            buf.writeString(anim.name);
            buf.writeFloat(anim.length * 20f); // 还原ticks
            buf.writeVarInt(anim.loopMode);

            if (format > 9) {
                buf.writeVarInt(standalone ? 0 : anim.unkInt1);
                buf.writeVarInt(standalone ? 0 : anim.unkInt2);

                int hasBlend = (anim.blendWeight != null) ? 1 : 0;
                buf.writeVarInt(hasBlend);
                if (hasBlend > 0) {
                    writeMolangValue(buf, anim.blendWeight);
                }
                buf.writeVarInt(standalone ? 0 : anim.unkInt4);
            }

            // 骨骼动画
            buf.writeVarInt(anim.boneAnimations.size());
            for (RawYsmModel.RawBoneAnimation ba : anim.boneAnimations) {
                buf.writeString(ba.boneName);
                writeChannel(buf, ba.rotation);
                writeChannel(buf, ba.position);
                writeChannel(buf, ba.scale);
            }

            // timeline
            buf.writeVarInt(anim.timelineEvents.size());
            for (RawYsmModel.RawTimelineEvent event : anim.timelineEvents) {
                writeInstructions(buf, event.events, mergeInstructions);
                buf.writeFloat(event.timestamp * 20f);
            }

            // sound effects
            if (format > 9) {
                buf.writeVarInt(anim.soundEffects.size());
                for (RawYsmModel.RawSoundEffect sfx : anim.soundEffects) {
                    buf.writeString(sfx.effectName);
                    buf.writeFloat(sfx.timestamp * 20f);
                }
            }
        }
    }

    private static void writeChannel(YSMByteBuf buf, List<RawYsmModel.RawKeyframe> keyframes) {
        buf.writeVarInt(keyframes.size());
        for (RawYsmModel.RawKeyframe kf : keyframes) {
            buf.writeFloat(kf.timestamp * 20f);
            buf.writeVarInt(kf.interpolationMode);

            if (kf.hasPreData) {
                for (int i = 0; i < 3; i++) writeMolangValue(buf, kf.rawValue(i, true));
                buf.writeVarInt(1);
                for (int i = 0; i < 3; i++) writeMolangValue(buf, kf.rawValue(i, false));
            } else {
                for (int i = 0; i < 3; i++) writeMolangValue(buf, kf.rawValue(i, false));
                buf.writeVarInt(0);
            }
        }
    }

    private static void writeMolangValue(YSMByteBuf buf, Object val) {
        if (val == null) {
            buf.writeByte((byte) 0);
        } else if (val instanceof Float) {
            buf.writeByte((byte) 0x01);
            buf.writeFloat((Float) val);
        } else if (val instanceof String) {
            buf.writeByte((byte) 0x02);
            buf.writeString((String) val);
        } else {
            throw new IllegalArgumentException("Unknown molang value type: " + val.getClass());
        }
    }

    private static void writeInstructions(YSMByteBuf buf, List<String> instructions, boolean merge) {
        if (merge && instructions.size() > 1) {
            buf.writeVarInt(1);
            buf.writeString(String.join("\n", instructions));
        } else {
            buf.writeVarInt(instructions.size());
            for (String instruction : instructions) buf.writeString(instruction);
        }
    }

    private static void writeAnimationControllers(YSMByteBuf buf, List<RawYsmModel.RawAnimationControllerFile> files,
                                                  int format, boolean writeName, boolean mergeInstructions) {
        buf.writeVarInt(files.size());

        for (RawYsmModel.RawAnimationControllerFile file : files) {
            if (writeName) buf.writeString(file.name != null ? file.name : "");
            buf.writeString(file.hash != null ? file.hash : "");
            writeAnimationControllerBody(buf, file.controllers, format, mergeInstructions);
        }
    }

    private static void writeAnimationControllerBody(YSMByteBuf buf, Map<String, RawYsmModel.RawAnimationController> controllers,
                                                      int format, boolean mergeInstructions) {
        buf.writeVarInt(controllers.size()); // 对应 animationCount
        for (RawYsmModel.RawAnimationController ac : controllers.values()) {
            buf.writeString(ac.animationName);
            buf.writeString(ac.initialState != null ? ac.initialState : "");

            buf.writeVarInt(ac.states.size());
            for (RawYsmModel.RawControllerState state : ac.states) {
                buf.writeString(state.name);

                // animations
                buf.writeVarInt(state.animations.size());
                for (Map.Entry<String, String> e : state.animations) {
                    buf.writeString(e.getKey());
                    buf.writeString(e.getValue());
                }

                // transitions
                buf.writeVarInt(state.transitions.size());
                for (Map.Entry<String, String> e : state.transitions) {
                    buf.writeString(e.getKey());
                    buf.writeString(e.getValue());
                }

                // on_entry
                writeInstructions(buf, state.onEntry, mergeInstructions);

                // on_exit
                writeInstructions(buf, state.onExit, mergeInstructions);

                // blend_transition
                if (!state.blendTransitions.isEmpty()) {
                    buf.writeVarInt(0);
                    buf.writeVarInt(state.blendTransitions.size());
                    for (Map.Entry<Float, Float> e : state.blendTransitions.entrySet()) {
                        buf.writeFloat(e.getKey());
                        buf.writeFloat(e.getValue());
                    }
                } else {
                    buf.writeVarInt(1);
                    buf.writeFloat(state.blendTransitionValue);
                }

                buf.writeVarInt(state.blendViaShortestPath ? 1 : 0);

                if (format > 26) {
                    buf.writeVarInt(state.soundEffects.size());
                    for (String eff : state.soundEffects) buf.writeString(eff);
                }
            }
        }
    }

    private static void writeTextureFiles(YSMByteBuf buf, Map<String, RawYsmModel.RawTexture> textures, Output output) {
        buf.writeVarInt(textures.size());
        for (RawYsmModel.RawTexture tex : textures.values()) {
            buf.writeString(tex.name);
            writeTexture(buf, tex, output);
        }
    }

    private static void writeTexture(YSMByteBuf buf, RawYsmModel.RawTexture texture, Output output) {
        buf.writeString(texture.hash == null ? "" : texture.hash);
        writeImage(buf, texture.data, texture.width, texture.height, texture.imageFormat, texture.unknownFlag, output);
        buf.writeVarInt(texture.subTextures.size());
        for (var layer : texture.subTextures) {
            buf.writeVarInt(layer.specularType);
            buf.writeString(layer.hash == null ? "" : layer.hash);
            writeImage(buf, layer.data, layer.width, layer.height, layer.imageFormat, layer.unknownFlag, output);
        }
    }

    private static void writeSoundFiles(YSMByteBuf buf, Map<String, RawYsmModel.RawDataFile> sounds, int format) {
        buf.writeVarInt(sounds.size());
        for (Map.Entry<String, RawYsmModel.RawDataFile> entry : sounds.entrySet()) {
            buf.writeString(entry.getKey());
            if (format > 15) {
                buf.writeString(entry.getValue().hash != null ? entry.getValue().hash : "");
            }
            buf.writeByteArray(entry.getValue().data);
        }
    }

    private static void writeFunctionFiles(YSMByteBuf buf, Map<String, RawYsmModel.RawTextFile> functions) {
        buf.writeVarInt(functions.size());
        for (Map.Entry<String, RawYsmModel.RawTextFile> entry : functions.entrySet()) {
            buf.writeString(entry.getKey());
            buf.writeString(entry.getValue().hash != null ? entry.getValue().hash : "");
            buf.writeByteArray(entry.getValue().bytes());
        }
    }

    private static void writeLanguageFiles(YSMByteBuf buf, Map<String, RawYsmModel.RawLanguageFile> languages) {
        buf.writeVarInt(languages.size());
        for (Map.Entry<String, RawYsmModel.RawLanguageFile> entry : languages.entrySet()) {
            buf.writeString(entry.getKey());
            buf.writeString(entry.getValue().hash != null ? entry.getValue().hash : "");
            Map<String, String> nodes = entry.getValue().data;
            buf.writeVarInt(nodes.size());
            for (Map.Entry<String, String> kv : nodes.entrySet()) {
                buf.writeString(kv.getKey());
                buf.writeString(kv.getValue());
            }
        }
    }

    private static void writeImage(YSMByteBuf buf, byte[] data, int width, int height, int format, int frames, Output output) {
        if (format == -1 && output == Output.NETWORK) {
            data = convertRgbaToPng(data, width, height);
            format = 2;
        }
        if (output == Output.STANDALONE) {
            if (format == 1) {
                // Standalone V3 reserves encoding 1 for raw RGBA. Folder/cache encoding 1 is BMP.
                data = transcodeBmpToPng(data);
                format = 2;
            } else if (format == -1) {
                format = 1;
            }
        }
        buf.writeByteArray(data);
        buf.writeVarInt(width);
        buf.writeVarInt(height);
        buf.writeVarInt(format);
        buf.writeVarInt(output == Output.STANDALONE ? 1 : frames);
    }

    private static void writeVector3D(YSMByteBuf buf, float[] vec) {
        writeVector3D(buf, vec, 0);
    }

    private static void writeVector3D(YSMByteBuf buf, float[] vec, int offset) {
        buf.writeFloat(vec[offset]);
        buf.writeFloat(vec[offset + 1]);
        buf.writeFloat(vec[offset + 2]);
    }

    private static void writeYsmJson(YSMByteBuf buf, RawYsmModel model, int format, Output output) {
        RawYsmModel.RawProperties props = model.properties;
        RawYsmModel.RawMetadata meta = model.metadata;
        boolean standalone = output == Output.STANDALONE;

        buf.writeString(props.sha256 != null ? props.sha256 : "");
        buf.writeVarInt(1); // isNewVersionYsm

        buf.writeString(meta.name != null ? meta.name : "");
        buf.writeString(meta.tips != null ? meta.tips : "");
        buf.writeString(meta.licenseType != null ? meta.licenseType : "");
        buf.writeString(meta.licenseDescription != null ? meta.licenseDescription : "");

        buf.writeVarInt(meta.authors.size());
        for (RawYsmModel.RawMetadata.Author author : meta.authors) {
            buf.writeString(author.name != null ? author.name : "");
            buf.writeString(author.role != null ? author.role : "");
            buf.writeVarInt(author.contacts.size());
            for (Map.Entry<String, String> c : author.contacts.entrySet()) {
                buf.writeString(c.getKey());
                buf.writeString(c.getValue());
            }
            buf.writeString(author.comment != null ? author.comment : "");
        }

        buf.writeVarInt(meta.links.size());
        for (Map.Entry<String, String> l : meta.links.entrySet()) {
            buf.writeString(l.getKey());
            buf.writeString(l.getValue());
        }

        buf.writeFloat(standalone ? props.heightScale : props.widthScale);
        buf.writeFloat(standalone ? props.widthScale : props.heightScale);

        // extra_animation
        buf.writeVarInt(props.extraAnimations.size());
        for (Map.Entry<String, String> e : props.extraAnimations.entrySet()) {
            buf.writeString(e.getKey());
            buf.writeString(e.getValue());
        }

        if (format > 9) {
            // extra_animation_buttons
            buf.writeVarInt(props.extraAnimationButtons.size());
            for (RawYsmModel.ExtraAnimationButton btn : props.extraAnimationButtons) {
                buf.writeString(btn.id != null ? btn.id : "");
                buf.writeString(btn.name != null ? btn.name : "");
                buf.writeVarInt(0); // buttonPadding

                buf.writeVarInt(btn.forms.size());
                for (RawYsmModel.ConfigForm form : btn.forms) {
                    buf.writeString(form.type != null ? form.type : "");
                    buf.writeString(form.title != null ? form.title : "");
                    buf.writeString(form.description != null ? form.description : "");
                    buf.writeString(form.defaultValue != null ? form.defaultValue : "");
                    buf.writeFloat(form.step);
                    buf.writeFloat(form.min);
                    buf.writeFloat(form.max);
                    buf.writeVarInt(form.labels.size());
                    for (Map.Entry<String, String> lb : form.labels.entrySet()) {
                        buf.writeString(lb.getKey());
                        buf.writeString(lb.getValue());
                    }
                }
            }

            // extra_animation_classify
            buf.writeVarInt(props.extraAnimationClassifies.size());
            for (RawYsmModel.ExtraAnimationClassify cls : props.extraAnimationClassifies) {
                buf.writeString(cls.id != null ? cls.id : "");
                buf.writeVarInt(cls.extras.size());
                for (Map.Entry<String, String> e : cls.extras.entrySet()) {
                    buf.writeString(e.getKey());
                    buf.writeString(e.getValue());
                }
            }
        }

        buf.writeString(props.defaultTexture != null ? props.defaultTexture : "");
        buf.writeString(props.previewAnimation != null ? props.previewAnimation : "");
        buf.writeVarInt(props.isFree ? 1 : 0);

        if (format > 4) {
            buf.writeVarInt(props.renderLayersFirst ? 1 : 0);
        }
        if (format >= 15) {
            buf.writeVarInt(props.allCutout ? 1 : 0);
            buf.writeVarInt(props.disablePreviewRotation ? 1 : 0);
        }

        if (format > 15) {
            buf.writeVarInt(props.guiNoLighting ? 1 : 0);
            if (format >= 32) {
                buf.writeVarInt(props.mergeMultilineExpr ? 1 : 0);
            }
            buf.writeString(props.guiForeground != null ? props.guiForeground : "");
            buf.writeString(props.guiBackground != null ? props.guiBackground : "");

            // 头像
            writeAvatars(buf, meta, output);
        }

        // 背景图
        if (format > 15) {
            buf.writeVarInt(props.backgroundImages.size());
            for (RawYsmModel.RawImage bg : props.backgroundImages) {
                buf.writeString(bg.name != null ? bg.name : "");
                writeImage(buf, bg.data, bg.width, bg.height, bg.format, bg.unknownFlag, output);
            }
        }
    }

    private static void writeAvatars(YSMByteBuf buf, RawYsmModel.RawMetadata metadata, Output output) {
        if (output == Output.STANDALONE) {
            var avatars = new LinkedHashMap<String, RawYsmModel.RawImage>();
            for (var author : metadata.authors) {
                if (author.avatarImage != null) avatars.putIfAbsent(author.name, author.avatarImage);
            }
            buf.writeVarInt(avatars.size());
            for (var entry : avatars.entrySet()) writeNamedImage(buf, entry.getKey(), entry.getValue(), output);
            return;
        }
        var avatars = new ArrayList<RawYsmModel.RawImage>();
        for (var author : metadata.authors) {
            if (author.avatarImage != null) avatars.add(author.avatarImage);
        }
        avatars.addAll(metadata.extraAvatars);
        buf.writeVarInt(avatars.size());
        for (var avatar : avatars) writeNamedImage(buf, avatar.name, avatar, output);
    }

    private static void writeNamedImage(YSMByteBuf buf, String name, RawYsmModel.RawImage image, Output output) {
        buf.writeString(name == null ? "" : name);
        writeImage(buf, image.data, image.width, image.height, image.format, image.unknownFlag, output);
    }

    private static byte[] transcodeBmpToPng(byte[] data) {
        try (var stream = new ByteArrayInputStream(data); var output = new ByteArrayOutputStream()) {
            BufferedImage image = ImageIO.read(stream);
            if (image == null) throw new IOException("Invalid BMP image");
            ImageIO.write(image, "PNG", output);
            return output.toByteArray();
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }

    private static byte[] convertRgbaToPng(byte[] rgbaData, int width, int height) {
        if (rgbaData == null || width <= 0 || height <= 0 || rgbaData.length < width * height * 4) {
            return rgbaData;
        }

        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        int[] pixels = new int[width * height];

        for (int i = 0; i < pixels.length; i++) {
            int r = rgbaData[i * 4] & 0xFF;
            int g = rgbaData[i * 4 + 1] & 0xFF;
            int b = rgbaData[i * 4 + 2] & 0xFF;
            int a = rgbaData[i * 4 + 3] & 0xFF;
            pixels[i] = (a << 24) | (r << 16) | (g << 8) | b;
        }

        img.setRGB(0, 0, width, height, pixels, 0, width);

        try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            ImageIO.write(img, "PNG", baos);
            return baos.toByteArray();
        } catch (IOException e) {
            e.printStackTrace();
            return rgbaData;
        }
    }
}
