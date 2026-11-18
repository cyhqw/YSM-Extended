//! Versioned YSM binary import. Java retains source discovery, encryption and cache containers.
use crate::{
    animation,
    geometry::{Bone, Cube, Geometry},
    model::{self, Model},
    wire::Reader,
    Result,
};
use serde_json::{json, Map, Value};
use sha2::{Digest, Sha256};

pub const NO_FOOTER: i32 = 0;
pub const YSM_FOOTER: i32 = 1;
pub const CACHE_FOOTER: i32 = 2;

pub fn parse(
    bytes: &[u8],
    format: i32,
    embedded: bool,
    footer_kind: i32,
    normalize: bool,
    output_limit: usize,
) -> Result<Model<'_>> {
    parse_transfer(
        bytes,
        format,
        embedded,
        footer_kind,
        normalize,
        output_limit,
        false,
    )
}

/// Omits the redundant body only for an already normalized internal cache.
pub fn parse_for_runtime(
    bytes: &[u8],
    format: i32,
    embedded: bool,
    footer_kind: i32,
    normalize: bool,
    output_limit: usize,
) -> Result<Model<'_>> {
    parse_transfer(
        bytes,
        format,
        embedded,
        footer_kind,
        normalize,
        output_limit,
        true,
    )
}

fn parse_transfer(
    bytes: &[u8],
    format: i32,
    embedded: bool,
    footer_kind: i32,
    normalize: bool,
    output_limit: usize,
    runtime_only: bool,
) -> Result<Model<'_>> {
    let mut reader = Reader::new(bytes);
    let format = if embedded { reader.int()? } else { format };
    if !(0..=32).contains(&format) {
        return Err(format!("Unsupported model format: {format}"));
    }
    let mut digest = Sha256::new();
    digest.update(format.to_be_bytes());
    digest.update(&bytes[reader.at..]);
    let source_id = format!("{:x}", digest.finalize());
    let mut parser = Parser {
        reader,
        model: Model::new(format),
        format,
    };
    parser.model.output_limit = output_limit;
    if format <= 15 {
        parser.legacy()?;
    } else {
        parser.modern()?;
    }
    parser.model.descriptor["projectiles"]
        .as_array_mut()
        .ok_or("Invalid projectile list")?
        .retain(|entity| {
            !entity["model"].is_null()
                && entity["textures"]
                    .as_object()
                    .is_some_and(|v| !v.is_empty())
        });
    parser.footer(footer_kind)?;
    parser.model.descriptor["sourceContentId"] = json!(source_id);
    if normalize {
        parser.model.normalize_for_cache()?;
    } else if format == 32 && footer_kind == CACHE_FOOTER {
        let body = &bytes[if embedded { 4 } else { 0 }..];
        if body.len() > output_limit {
            return Err("Native model output exceeds loading budget".into());
        }
        if runtime_only {
            parser.model.omit_cache_body = true;
        } else {
            parser.model.cache_body = Some(body.to_vec());
        }
    }
    Ok(parser.model)
}

struct Parser<'a> {
    reader: Reader<'a>,
    model: Model<'a>,
    format: i32,
}
impl<'a> Parser<'a> {
    fn strings(&mut self) -> Result<Value> {
        let mut out = Vec::new();
        for _ in 0..self.reader.count()? {
            out.push(json!(self.reader.string()?));
        }
        Ok(Value::Array(out))
    }
    fn map(&mut self) -> Result<Value> {
        let mut out = Map::new();
        for _ in 0..self.reader.count()? {
            out.insert(self.reader.string()?, json!(self.reader.string()?));
        }
        Ok(Value::Object(out))
    }
    fn pairs(&mut self) -> Result<Value> {
        let mut out = Vec::new();
        for _ in 0..self.reader.count()? {
            out.push(json!({"key":self.reader.string()?,"value":self.reader.string()?}));
        }
        Ok(Value::Array(out))
    }
    fn asset(&mut self) -> Result<usize> {
        let bytes = self.reader.array()?;
        Ok(self.model.add_asset(bytes))
    }
    fn vector(&mut self) -> Result<[f32; 3]> {
        Ok([
            self.reader.float()?,
            self.reader.float()?,
            self.reader.float()?,
        ])
    }
    fn geometry(&mut self, kind: i32, hash: String) -> Result<Value> {
        let mut bones = Vec::new();
        for _ in 0..self.reader.count()? {
            let parent = self.reader.string()?;
            let mut cubes = Vec::new();
            for _ in 0..self.reader.count()? {
                let count = self.reader.count()?;
                if count > self.reader.bytes.len().saturating_sub(self.reader.at) / 92 {
                    return Err("Invalid geometry face count".into());
                }
                let mut faces = Vec::with_capacity(count);
                for _ in 0..count {
                    let mut face = [0.; 23];
                    for n in &mut face {
                        *n = self.reader.float()?;
                    }
                    faces.push(face);
                }
                cubes.push(Cube {
                    faces,
                    pads: [self.reader.var()?, self.reader.var()?, self.reader.var()?],
                });
            }
            let name = self.reader.string()?;
            let pads = [
                self.reader.var()?,
                self.reader.var()?,
                self.reader.var()?,
                self.reader.var()?,
                self.reader.var()?,
            ];
            let pivot = self.vector()?;
            let rotation = self.vector()?;
            bones.push(Bone {
                name,
                parent,
                pads,
                pivot,
                rotation,
                cubes,
            });
        }
        let identifier = self.reader.string()?;
        let mut dimensions = [
            self.reader.float()?,
            self.reader.float()?,
            self.reader.float()?,
            self.reader.float()?,
            0.,
            0.,
        ];
        let count = self.reader.count()?;
        if count > self.reader.bytes.len().saturating_sub(self.reader.at) / 4 {
            return Err("Invalid model bounds offset count".into());
        }
        let mut offsets = Vec::with_capacity(count);
        for _ in 0..count {
            offsets.push(self.reader.float()?);
        }
        dimensions[4] = self.reader.float()?;
        dimensions[5] = self.reader.float()?;
        if self.reader.var()? > 0 {
            self.legacy_metadata()?;
        }
        let pads = [self.reader.var()?, self.reader.var()?, self.reader.var()?];
        // Validate cycles before Java's recursive consumers see the geometry.
        crate::geometry::hierarchy(&bones)?;
        Ok(self.model.add_geometry(
            Geometry {
                present: true,
                identifier,
                dimensions,
                offsets: Some(offsets),
                pads,
                bones,
                legacy: String::new(),
            },
            kind,
            hash,
        ))
    }
    fn animation(&mut self, kind: i32, hash: String) -> Result<Value> {
        let file = animation::read_binary(&mut self.reader, self.format, kind, hash)?;
        Ok(self.model.add_animation(file))
    }
    fn arrow_index(&mut self) -> usize {
        let entries = self.model.descriptor["projectiles"].as_array_mut().unwrap();
        if let Some(index) = entries
            .iter()
            .position(|v| v["matchIds"][0].as_str() == Some("minecraft:arrow"))
        {
            return index;
        }
        let mut entity = model::sub_entity();
        entity["matchIds"] = json!(["minecraft:arrow"]);
        let index = entries.len();
        entries.push(entity);
        index
    }
    fn assign_geometry(&mut self, geometry: Value) -> Result<()> {
        match model::integer(&geometry, "modelType") {
            1 => self.model.descriptor["mainEntity"]["mainModel"] = geometry,
            2 => self.model.descriptor["mainEntity"]["armModel"] = geometry,
            3 => {
                let index = self.arrow_index();
                self.model.descriptor["projectiles"][index]["model"] = geometry;
            }
            kind => return Err(format!("Unknown model type: {kind}")),
        }
        Ok(())
    }
    fn assign_animation(&mut self, animation: Value) {
        let kind = model::integer(&animation, "animType");
        let key = model::animation_key(kind);
        if kind == 5 {
            let index = self.arrow_index();
            self.model.descriptor["projectiles"][index]["animationFiles"][key] = animation;
        } else {
            self.model.descriptor["mainEntity"]["animationFiles"][key] = animation;
        }
    }
    fn data_files(&mut self, hashes: bool) -> Result<Value> {
        let mut files = Map::new();
        for _ in 0..self.reader.count()? {
            let name = self.reader.string()?;
            let hash = if hashes {
                self.reader.string()?
            } else {
                String::new()
            };
            let asset = self.asset()?;
            files.insert(name, json!({"hash":hash,"nativeAsset":asset}));
        }
        Ok(Value::Object(files))
    }
    fn modern(&mut self) -> Result<()> {
        let sounds = self.data_files(true)?;
        self.model.descriptor["soundFiles"] = sounds;
        let functions = self.data_files(true)?;
        self.model.descriptor["functionFiles"] = functions;
        let mut languages = Map::new();
        for _ in 0..self.reader.count()? {
            let name = self.reader.string()?;
            let hash = self.reader.string()?;
            let data = self.map()?;
            languages.insert(name, json!({"hash":hash,"data":data}));
        }
        self.model.descriptor["languageFiles"] = Value::Object(languages);
        let mut vehicles = Vec::new();
        for i in 0..self.reader.count()? {
            vehicles.push(self.sub_entity(i)?);
        }
        self.model.descriptor["vehicles"] = Value::Array(vehicles);
        if self.format < 26 {
            self.reader.var()?;
        } else {
            let mut projectiles = Vec::new();
            for i in 0..self.reader.count()? {
                projectiles.push(self.sub_entity(i)?);
            }
            self.model.descriptor["projectiles"] = Value::Array(projectiles);
        }
        if self.reader.var()? != 1 {
            return Err("Expected 1 after SubEntities".into());
        }
        let mut animations = Map::new();
        for _ in 0..self.reader.count()? {
            let kind = self.reader.var()?;
            let hash = self.reader.string()?;
            animations.insert(model::animation_key(kind), self.animation(kind, hash)?);
        }
        self.model.descriptor["mainEntity"]["animationFiles"] = Value::Object(animations);
        let controllers = self.controllers(true)?;
        self.model.descriptor["mainEntity"]["animationControllerFiles"] = controllers;
        let mut textures = Map::new();
        for _ in 0..self.reader.count()? {
            let name = self.reader.string()?;
            let mut texture = self.texture()?;
            texture["name"] = json!(name);
            textures.insert(name, texture);
        }
        self.model.descriptor["mainEntity"]["textures"] = Value::Object(textures);
        for _ in 0..self.reader.count()? {
            let kind = self.reader.var()?;
            let hash = self.reader.string()?;
            let geometry = self.geometry(kind, hash)?;
            self.assign_geometry(geometry)?;
        }
        self.metadata()
    }
    fn sub_entity(&mut self, index: usize) -> Result<Value> {
        let legacy_name = if self.format <= 26 {
            self.reader.string()?
        } else {
            String::new()
        };
        let mut entity = model::sub_entity();
        for _ in 0..self.reader.count()? {
            let hash = self.reader.string()?;
            entity["animationFiles"]["sub_anim"] = self.animation(0, hash)?;
        }
        entity["animationControllerFiles"] = self.controllers(false)?;
        let mut texture = self.texture()?;
        let name = format!("base_texture_{index}");
        texture["name"] = json!(name);
        entity["textures"][name] = texture;
        let hash = self.reader.string()?;
        entity["model"] = self.geometry(0, hash)?;
        entity["matchIds"] = if self.format > 26 {
            self.strings()?
        } else {
            json!([if legacy_name.is_empty() {
                "unknown"
            } else {
                &legacy_name
            }])
        };
        Ok(entity)
    }
    fn texture(&mut self) -> Result<Value> {
        let hash = self.reader.string()?;
        let asset = self.asset()?;
        let mut texture = json!({"hash":hash,"nativeAsset":asset,"width":self.reader.var()?,"height":self.reader.var()?,"imageFormat":self.reader.var()?,"unknownFlag":self.reader.var()?,"subTextures":[]});
        let mut subs = Vec::new();
        for _ in 0..self.reader.count()? {
            let kind = self.reader.var()?;
            let hash = self.reader.string()?;
            let asset = self.asset()?;
            subs.push(json!({"specularType":kind,"hash":hash,"nativeAsset":asset,"width":self.reader.var()?,"height":self.reader.var()?,"imageFormat":self.reader.var()?,"unknownFlag":self.reader.var()?}));
        }
        texture["subTextures"] = Value::Array(subs);
        Ok(texture)
    }
    fn image(&mut self, legacy: bool) -> Result<Value> {
        let name = self.reader.string()?;
        let asset = self.asset()?;
        let width = self.reader.var()?;
        let height = self.reader.var()?;
        let format = if legacy { -1 } else { self.reader.var()? };
        let flag = if legacy { 0 } else { self.reader.var()? };
        Ok(
            json!({"name":name,"nativeAsset":asset,"width":width,"height":height,"format":format,"unknownFlag":flag}),
        )
    }
    fn controllers(&mut self, named: bool) -> Result<Value> {
        let mut files = Vec::new();
        for index in 0..self.reader.count()? {
            let (legacy, name, hash) = if self.format <= 15 {
                (
                    self.reader.var()?,
                    json!(format!("legacy_controller_{index}")),
                    Value::Null,
                )
            } else {
                (
                    0,
                    if named {
                        json!(self.reader.string()?)
                    } else {
                        Value::Null
                    },
                    json!(self.reader.string()?),
                )
            };
            let mut controllers = Map::new();
            for _ in 0..self.reader.count()? {
                let name = self.reader.string()?;
                let initial = self.reader.string()?;
                let mut states = Vec::new();
                for _ in 0..self.reader.count()? {
                    let mut state = json!({"name":self.reader.string()?,"animations":self.pairs()?,"transitions":self.pairs()?,"onEntry":self.strings()?,"onExit":self.strings()?,"blendTransitionValue":0.,"blendTransitions":{},"soundEffects":[]});
                    if self.reader.var()? != 0 {
                        state["blendTransitionValue"] = model::float_json(self.reader.float()?);
                    } else {
                        let mut blends = Map::new();
                        for _ in 0..self.reader.count()? {
                            let time = self.reader.float()?;
                            let key = if time == f32::INFINITY {
                                "Infinity".into()
                            } else if time == f32::NEG_INFINITY {
                                "-Infinity".into()
                            } else {
                                time.to_string()
                            };
                            blends.insert(key, model::float_json(self.reader.float()?));
                        }
                        state["blendTransitions"] = Value::Object(blends);
                    }
                    state["blendViaShortestPath"] = json!(self.reader.var()? != 0);
                    if self.format > 26 {
                        state["soundEffects"] = self.strings()?;
                    }
                    states.push(state);
                }
                controllers.insert(
                    name.clone(),
                    json!({"animationName":name,"initialState":initial,"states":states}),
                );
            }
            files.push(json!({"name":name,"hash":hash,"legacyUnknownInt":legacy,"controllers":controllers}));
        }
        Ok(Value::Array(files))
    }
    fn legacy_metadata(&mut self) -> Result<()> {
        self.model.descriptor["metadata"]["name"] = json!(self.reader.string()?);
        self.model.descriptor["metadata"]["tips"] = json!(self.reader.string()?);
        self.strings()?;
        for _ in 0..self.reader.count()? {
            let mut author = model::author();
            author["name"] = json!(self.reader.string()?);
            self.model.descriptor["metadata"]["authors"]
                .as_array_mut()
                .unwrap()
                .push(author);
        }
        self.model.descriptor["metadata"]["licenseType"] = json!(self.reader.string()?);
        self.model.descriptor["properties"]["isFree"] = json!(self.reader.var()? != 0);
        Ok(())
    }
    fn metadata(&mut self) -> Result<()> {
        self.model.descriptor["properties"]["sha256"] = json!(self.reader.string()?);
        let modern = self.reader.var()? != 0;
        if modern {
            if self.format <= 15 {
                self.reader.var()?;
            }
            for field in ["name", "tips", "licenseType", "licenseDescription"] {
                self.model.descriptor["metadata"][field] = json!(self.reader.string()?);
            }
            for _ in 0..self.reader.count()? {
                let mut author = model::author();
                author["name"] = json!(self.reader.string()?);
                author["role"] = json!(self.reader.string()?);
                author["contacts"] = self.map()?;
                author["comment"] = json!(self.reader.string()?);
                self.model.descriptor["metadata"]["authors"]
                    .as_array_mut()
                    .unwrap()
                    .push(author);
            }
            let links = self.map()?;
            for (key, value) in model::object(&links)? {
                self.model.descriptor["metadata"]["links"][key] = value.clone();
            }
        }
        if !modern && self.format <= 15 {
            return Ok(());
        }
        for field in ["widthScale", "heightScale"] {
            self.model.descriptor["properties"][field] = model::float_json(self.reader.float()?);
        }
        let extras = self.map()?;
        for (key, value) in model::object(&extras)? {
            self.model.descriptor["properties"]["extraAnimations"][key] = value.clone();
        }
        if self.format > 9 {
            let mut buttons = Vec::new();
            for _ in 0..self.reader.count()? {
                let id = self.reader.string()?;
                let name = self.reader.string()?;
                self.reader.var()?;
                let mut forms = Vec::new();
                for _ in 0..self.reader.count()? {
                    let mut form = json!({});
                    for field in ["type", "title", "description", "defaultValue"] {
                        form[field] = json!(self.reader.string()?);
                    }
                    for field in ["step", "min", "max"] {
                        form[field] = model::float_json(self.reader.float()?);
                    }
                    form["labels"] = self.map()?;
                    forms.push(form);
                }
                buttons.push(json!({"id":id,"name":name,"forms":forms}));
            }
            self.model.descriptor["properties"]["extraAnimationButtons"] = Value::Array(buttons);
            let mut classes = Vec::new();
            for _ in 0..self.reader.count()? {
                classes.push(json!({"id":self.reader.string()?,"extras":self.map()?}));
            }
            self.model.descriptor["properties"]["extraAnimationClassifies"] = Value::Array(classes);
        }
        self.model.descriptor["properties"]["defaultTexture"] = json!(self.reader.string()?);
        self.model.descriptor["properties"]["previewAnimation"] = json!(self.reader.string()?);
        self.model.descriptor["properties"]["isFree"] = json!(self.reader.var()? != 0);
        if self.format > 4 {
            self.model.descriptor["properties"]["renderLayersFirst"] =
                json!(self.reader.var()? != 0);
        }
        if self.format >= 15 {
            for field in ["allCutout", "disablePreviewRotation"] {
                self.model.descriptor["properties"][field] = json!(self.reader.var()? != 0);
            }
        }
        if self.format > 15 {
            self.model.descriptor["properties"]["guiNoLighting"] = json!(self.reader.var()? != 0);
            if self.format >= 32 {
                self.model.descriptor["properties"]["mergeMultilineExpr"] =
                    json!(self.reader.var()? != 0);
            }
            for field in ["guiForeground", "guiBackground"] {
                self.model.descriptor["properties"][field] = json!(self.reader.string()?);
            }
            let mut avatars = Vec::new();
            for _ in 0..self.reader.count()? {
                avatars.push(self.image(false)?);
            }
            self.model.assign_avatars(avatars)?;
            let mut backgrounds = Vec::new();
            for _ in 0..self.reader.count()? {
                backgrounds.push(self.image(false)?);
            }
            self.model.descriptor["properties"]["backgroundImages"] = Value::Array(backgrounds);
        }
        Ok(())
    }
    fn legacy(&mut self) -> Result<()> {
        let skip = self.reader.count()?;
        self.reader.take(skip)?;
        let mut geometries = Vec::new();
        for _ in 0..self.reader.count()? {
            let kind = self.reader.var()?;
            if self.reader.var()? != 1 {
                return Err("Expected geometry flag 1".into());
            }
            let geometry = self.geometry(kind, String::new())?;
            self.assign_geometry(geometry.clone())?;
            geometries.push(geometry);
        }
        let mut animations = Vec::new();
        for _ in 0..self.reader.count()? {
            let kind = self.reader.var()?;
            if self.reader.var()? != 1 {
                return Err("Expected animation flag 1".into());
            }
            let animation = self.animation(kind, String::new())?;
            self.assign_animation(animation.clone());
            animations.push(animation);
        }
        if self.format > 9 {
            let controllers = self.controllers(false)?;
            self.model.descriptor["mainEntity"]["animationControllerFiles"] = controllers;
            for _ in 0..self.reader.count()? {
                let name = self.reader.string()?;
                let hash = self.reader.string()?;
                for file in self.model.descriptor["mainEntity"]["animationControllerFiles"]
                    .as_array_mut()
                    .unwrap()
                {
                    if model::text(file, "name") == name {
                        file["hash"] = json!(hash);
                        break;
                    }
                }
            }
        }
        for _ in 0..self.reader.count()? {
            let name = self.reader.string()?;
            if self.format < 4 && self.reader.var()? != 1 {
                return Err("Expected legacy texture flag 1".into());
            }
            let asset = self.asset()?;
            let mut texture = json!({"name":name,"hash":null,"nativeAsset":asset,"width":self.reader.var()?,"height":self.reader.var()?,"imageFormat":-1,"unknownFlag":0,"subTextures":[]});
            if self.format >= 4 {
                let mut subs = Vec::new();
                for _ in 0..self.reader.count()? {
                    let kind = self.reader.var()?;
                    let asset = self.asset()?;
                    subs.push(json!({"specularType":kind,"hash":null,"nativeAsset":asset,"width":self.reader.var()?,"height":self.reader.var()?,"imageFormat":-1,"unknownFlag":0}));
                }
                texture["subTextures"] = Value::Array(subs);
            }
            if (self.format < 4 && name == "arrow.png") || (self.format >= 4 && name == "/ARROW\\")
            {
                let i = self.arrow_index();
                self.model.descriptor["projectiles"][i]["textures"][name] = texture;
            } else {
                self.model.descriptor["mainEntity"]["textures"][name] = texture;
            }
        }
        if self.format > 9 {
            let sounds = self.data_files(false)?;
            self.model.descriptor["soundFiles"] = sounds;
            for _ in 0..self.reader.count()? {
                let name = self.reader.string()?;
                let hash = self.reader.string()?;
                if let Some(file) = self.model.descriptor["soundFiles"].get_mut(&name) {
                    file["hash"] = json!(hash);
                }
            }
        }
        let mut avatars = Vec::new();
        if self.format >= 4 {
            for _ in 0..self.reader.count()? {
                avatars.push(self.image(true)?);
            }
        }
        for _ in 0..self.reader.count()? {
            let kind = self.reader.var()?;
            let hash = self.reader.string()?;
            for geometry in &mut geometries {
                if model::integer(geometry, "modelType") == kind {
                    geometry["sha256"] = json!(hash);
                }
            }
        }
        for geometry in geometries {
            self.assign_geometry(geometry)?;
        }
        for _ in 0..self.reader.count()? {
            let kind = self.reader.var()?;
            let hash = self.reader.string()?;
            let file = animations
                .iter_mut()
                .rev()
                .find(|v| model::integer(v, "animType") == kind)
                .ok_or("Animation hash refers to missing file")?;
            file["fileHash"] = json!(hash);
            self.model.animations[model::integer(file, "nativeAnimation") as usize].file_hash =
                hash;
        }
        for animation in animations {
            self.assign_animation(animation);
        }
        for _ in 0..self.reader.count()? {
            let name = self.reader.string()?;
            let hash = self.reader.string()?;
            if let Some(texture) = self.model.descriptor["mainEntity"]["textures"].get_mut(&name) {
                texture["hash"] = json!(hash);
            }
            if self.format >= 4 {
                for _ in 0..self.reader.count()? {
                    let kind = self.reader.var()?;
                    let hash = self.reader.string()?;
                    if let Some(texture) =
                        self.model.descriptor["mainEntity"]["textures"].get_mut(&name)
                    {
                        for sub in texture["subTextures"].as_array_mut().unwrap() {
                            if model::integer(sub, "specularType") == kind {
                                sub["hash"] = json!(hash);
                                break;
                            }
                        }
                    }
                }
            }
        }
        if self.format < 4 {
            self.model.descriptor["properties"]["sha256"] = json!(self.reader.string()?);
        } else {
            let projectile_texture_names: Vec<String> = self.model.descriptor["projectiles"]
                .as_array()
                .unwrap()
                .iter()
                .flat_map(|v| v["textures"].as_object().unwrap().keys().cloned())
                .collect();
            for name in projectile_texture_names {
                self.model.descriptor["mainEntity"]["textures"]
                    .as_object_mut()
                    .unwrap()
                    .remove(&name);
            }
            self.metadata()?;
            self.model.assign_avatars(avatars)?;
        }
        Ok(())
    }
    fn footer(&mut self, kind: i32) -> Result<()> {
        match kind {
            NO_FOOTER => {}
            YSM_FOOTER if self.format < 9 => {}
            YSM_FOOTER => {
                // The standalone Java reader retains fields read before a footer failure.
                // Container/core corruption still fails; only this optional footer is tolerant.
                if let Err(warning) = self.standalone_footer() {
                    self.model.descriptor["footerWarning"] = json!(warning);
                }
            }
            CACHE_FOOTER => {
                let version = self.reader.var()?;
                let flag = self.reader.var()?;
                let rand = if flag != 0 {
                    self.reader.string()?
                } else {
                    String::new()
                };
                let time = self.reader.var_long()?;
                let extra = if flag != 0 {
                    self.reader.string()?
                } else {
                    String::new()
                };
                let unknown = if flag != 0 { self.reader.var()? } else { 0 };
                self.model.descriptor["footer"] = json!({"version":version,"unkInt1":flag,"rand":rand,"time":time,"extra":extra,"unkInt2":unknown});
            }
            _ => return Err("Unknown model footer kind".into()),
        }
        Ok(())
    }
    fn standalone_footer(&mut self) -> Result<()> {
        self.model.descriptor["footer"]["version"] = json!(if self.format > 26 {
            self.reader.var()?
        } else {
            self.format
        });
        self.model.descriptor["footer"]["unkInt1"] = json!(self.reader.var()?);
        self.model.descriptor["footer"]["rand"] = json!(self.reader.string()?);
        self.model.descriptor["footer"]["time"] = json!(self.reader.var_long()?);
        self.model.descriptor["footer"]["extra"] = json!(self.reader.string()?);
        if self.format >= 24 {
            self.model.descriptor["footer"]["unkInt2"] = json!(self.reader.var()?);
        }
        Ok(())
    }
}
