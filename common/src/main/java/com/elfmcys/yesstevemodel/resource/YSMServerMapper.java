package com.elfmcys.yesstevemodel.resource;

import com.elfmcys.yesstevemodel.model.format.ServerModelInfo;
import com.elfmcys.yesstevemodel.resource.models.*;
import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;
import com.elfmcys.yesstevemodel.client.gui.custom.AbstractConfig;
import com.elfmcys.yesstevemodel.client.gui.custom.ExtraAnimationButtons;
import com.elfmcys.yesstevemodel.client.gui.custom.configs.CheckboxConfig;
import com.elfmcys.yesstevemodel.client.gui.custom.configs.RadioConfig;
import com.elfmcys.yesstevemodel.client.gui.custom.configs.RangeConfig;
import com.elfmcys.yesstevemodel.util.data.OrderedStringMap;
import com.elfmcys.yesstevemodel.util.data.StringMapPair;
import com.elfmcys.yesstevemodel.util.data.StringPair;
import it.unimi.dsi.fastutil.objects.Object2ObjectArrayMap;
import java.util.*;

/** Metadata conversion only: never loads textures, renderers, audio codecs, or client geometry. */
public final class YSMServerMapper {
    private static final OrderedStringMap<String, String> DEFAULT_EXTRA_ANIM;
    static {
        Object2ObjectArrayMap<String, String> names = new Object2ObjectArrayMap<>();
        for (int i = 0; i < 10; i++) names.put("extra" + i, String.valueOf(i));
        DEFAULT_EXTRA_ANIM = new OrderedStringMap<>(names);
    }
    private YSMServerMapper() {}
    public static ServerModelInfo buildModelInfo(RawYsmModel raw/*, String modelId*/) {
        int bones = 0;
        int cubes = 0;
        int faces = 0;
        if (raw.mainEntity.mainModel != null) {
            bones = raw.mainEntity.mainModel.bones.size();
            for (RawYsmModel.RawBone bone : raw.mainEntity.mainModel.bones) {
                cubes += bone.cubes.size();
                for (RawYsmModel.RawCube cube : bone.cubes) {
                    faces += cube.faces.size();
                }
            }
        }
        return buildModelInfo(raw, new MainModelInfo(bones, cubes, faces));
    }

    public static ServerModelInfo buildModelInfo(RawYsmModel raw, MainModelInfo stats) {
        Map<String, Map<String, String>> translations = new LinkedHashMap<>();
        raw.languageFiles.forEach((locale, language) -> translations.put(locale, language.data));
        return buildModelInfo(raw.metadata, raw.properties, raw.footer, translations, stats);
    }

    public static ServerModelInfo buildModelInfo(RawYsmModel.RawMetadata rm, RawYsmModel.RawProperties rp,
                                                  RawYsmModel.RawFooter footer, Map<String, Map<String, String>> translations,
                                                  MainModelInfo stats) {
        List<AuthorInfo> authors = new ArrayList<>();
        for (RawYsmModel.RawMetadata.Author a : rm.authors) {
            authors.add(new AuthorInfo(a.name, a.role, new OrderedStringMap<>(new Object2ObjectArrayMap<>(a.contacts)), a.comment));
        }

        Metadata extraInfo = new Metadata(rm.name, rm.tips, new StringPair(rm.licenseType, rm.licenseDescription), authors.toArray(new AuthorInfo[0]), new OrderedStringMap<>(new Object2ObjectArrayMap<>(rm.links)));

        List<StringMapPair> classifyList = new ArrayList<>();
        for (RawYsmModel.ExtraAnimationClassify rCls : rp.extraAnimationClassifies) {
            classifyList.add(new StringMapPair(rCls.id, new OrderedStringMap<>(new Object2ObjectArrayMap<>(rCls.extras))));
        }

        List<ExtraAnimationButtons> buttonsList = new ArrayList<>();
        for (RawYsmModel.ExtraAnimationButton rBtn : rp.extraAnimationButtons) {
            List<AbstractConfig> metaList = new ArrayList<>();
            for (RawYsmModel.ConfigForm form : rBtn.forms) {
                if ("checkbox".equals(form.type)) {
                    metaList.add(new CheckboxConfig(form.title, form.description, form.defaultValue));
                } else if ("radio".equals(form.type)) {
                    metaList.add(new RadioConfig(form.title, form.description, form.defaultValue, new OrderedStringMap<>(new Object2ObjectArrayMap<>(form.labels))));
                } else if ("range".equals(form.type)) {
                    metaList.add(new RangeConfig(form.title, form.description, form.defaultValue, form.step, form.min, form.max));
                }
            }
            buttonsList.add(new ExtraAnimationButtons(rBtn.id, rBtn.name, rBtn.description, metaList.toArray(new AbstractConfig[0])));
        }
        ModelProperties properties = new ModelProperties(rp.heightScale,
                rp.widthScale,
                rp.defaultTexture,
                rp.previewAnimation,
                rp.extraAnimations.isEmpty() ? DEFAULT_EXTRA_ANIM : new OrderedStringMap<>(new Object2ObjectArrayMap<>(rp.extraAnimations)),
                buttonsList.toArray(new ExtraAnimationButtons[0]),
                classifyList.toArray(new StringMapPair[0]),
                rp.isFree,
                rp.renderLayersFirst,
                rp.disablePreviewRotation);

        return new ServerModelInfo(extraInfo,
                properties,
                stats,
                footer.version,
                rp.sha256 != null ? rp.sha256 : "",
                footer.extra, footer.time, footer.rand,
                translations);
    }

}
