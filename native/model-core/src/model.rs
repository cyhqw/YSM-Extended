//! A single parsed owner supplies cache serialization and the client assembly transfer.
use crate::{
    animation::{self, AnimationFile},
    geometry::{self, Geometry},
    wire::Writer,
    Result,
};
use serde_json::{json, Map, Value};
use sha2::{Digest, Sha256};
use std::collections::HashSet;
use std::time::Instant;

pub const TRANSFER_MAGIC: i32 = 0x594d5031;

pub fn float_json(value: f32) -> Value {
    if value.is_finite() {
        json!(value)
    } else {
        Value::String(
            if value.is_nan() {
                "NaN"
            } else if value.is_sign_positive() {
                "Infinity"
            } else {
                "-Infinity"
            }
            .into(),
        )
    }
}
pub fn text<'a>(value: &'a Value, field: &str) -> &'a str {
    value.get(field).and_then(Value::as_str).unwrap_or("")
}
pub fn integer(value: &Value, field: &str) -> i32 {
    value.get(field).and_then(Value::as_i64).unwrap_or(0) as i32
}
pub fn number(value: &Value, field: &str) -> f32 {
    value
        .get(field)
        .and_then(|v| {
            v.as_f64()
                .map(|n| n as f32)
                .or_else(|| v.as_str().and_then(|s| s.parse().ok()))
        })
        .unwrap_or(0.)
}
fn boolean(value: &Value, field: &str) -> bool {
    value.get(field).and_then(Value::as_bool).unwrap_or(false)
}
pub fn object(value: &Value) -> Result<&Map<String, Value>> {
    value
        .as_object()
        .ok_or_else(|| "Expected model object".into())
}
pub fn array(value: &Value) -> Result<&Vec<Value>> {
    value.as_array().ok_or_else(|| "Expected model list".into())
}

pub fn metadata() -> Value {
    json!({"name":"","tips":"","licenseType":"","licenseDescription":"","authors":[],"links":{},"extraAvatars":[]})
}
pub fn author() -> Value {
    json!({"name":"","role":"","comment":"","contacts":{},"avatar":"","avatarImage":null})
}
pub fn entity() -> Value {
    json!({"mainModel":null,"armModel":null,"textures":{},"animationFiles":{},"animationControllerFiles":[]})
}
pub fn sub_entity() -> Value {
    json!({"matchIds":[],"model":null,"textures":{},"animationFiles":{},"animationControllerFiles":[]})
}
pub fn properties() -> Value {
    json!({"sha256":"","widthScale":0.7f32,"heightScale":0.7f32,"defaultTexture":"default","previewAnimation":"",
    "isFree":false,"renderLayersFirst":false,"allCutout":false,"disablePreviewRotation":false,"guiNoLighting":false,"mergeMultilineExpr":false,
    "guiForeground":"","guiBackground":"","backgroundImages":[],"extraAnimations":{},"extraAnimationClassifies":[],"extraAnimationButtons":[]})
}
pub fn footer() -> Value {
    json!({"version":65535,"unkInt1":1,"rand":"","time":0,"extra":"","unkInt2":0})
}

pub struct Model<'a> {
    pub descriptor: Value,
    pub assets: Vec<&'a [u8]>,
    pub geometries: Vec<Geometry>,
    pub animations: Vec<AnimationFile>,
    pub source_format: i32,
    pub cache_body: Option<Vec<u8>>,
    pub(crate) omit_cache_body: bool,
    pub output_limit: usize,
}

impl<'a> Model<'a> {
    pub fn new(source_format: i32) -> Self {
        Self {
            descriptor: json!({"formatVersion":32,"metadata":metadata(),"properties":properties(),"mainEntity":entity(),
            "vehicles":[],"projectiles":[],"soundFiles":{},"functionFiles":{},"languageFiles":{},"footer":footer()}),
            assets: Vec::new(),
            geometries: Vec::new(),
            animations: Vec::new(),
            source_format,
            cache_body: None,
            omit_cache_body: false,
            output_limit: usize::MAX,
        }
    }
    pub fn add_asset(&mut self, bytes: &'a [u8]) -> usize {
        let n = self.assets.len();
        self.assets.push(bytes);
        n
    }
    pub fn add_geometry(&mut self, geometry: Geometry, model_type: i32, hash: String) -> Value {
        let index = self.geometries.len();
        self.geometries.push(geometry);
        json!({"nativeGeometry":index,"modelType":model_type,"sha256":hash})
    }
    pub fn add_animation(&mut self, file: AnimationFile) -> Value {
        let value = json!({"nativeAnimation":self.animations.len(),"animType":file.anim_type,"fileHash":file.file_hash});
        self.animations.push(file);
        value
    }

    /// Preserve the catalog's source view, then apply the format32 writer/reader semantics.
    pub fn normalize_for_cache(&mut self) -> Result<()> {
        let serialized = Instant::now();
        let mut body = Writer::new(self.output_limit);
        self.write_cache_body(&mut body)?;
        self.cache_body = Some(body.bytes);
        let serialized_nanos = serialized.elapsed().as_nanos() as u64;
        let catalog = self.descriptor.clone();
        self.descriptor["catalog"] = catalog;
        self.descriptor["cacheSerializeNanos"] = json!(serialized_nanos);
        for file in &mut self.animations {
            animation::normalize_for_cache(file);
        }
        for geometry in &mut self.geometries {
            if geometry.offsets.is_none() {
                geometry.offsets = Some(Vec::new());
            }
        }
        for group in ["vehicles", "projectiles"] {
            for (index, entity) in self.descriptor[group]
                .as_array_mut()
                .ok_or("Invalid subentities")?
                .iter_mut()
                .enumerate()
            {
                let textures = entity["textures"].as_object().ok_or("Invalid textures")?;
                let Some(texture) = textures.values().next() else {
                    return Err("Subentity has no texture".into());
                };
                let mut texture = texture.clone();
                normalize_texture(&mut texture);
                let name = format!("base_texture_{index}");
                texture["name"] = json!(name);
                entity["textures"] = json!({ name: texture });
                let animations = entity["animationFiles"]
                    .as_object()
                    .ok_or("Invalid animations")?;
                entity["animationFiles"] = if let Some(file) = animations.values().next_back() {
                    let mut file = file.clone();
                    file["animType"] = json!(0);
                    self.animations[integer(&file, "nativeAnimation") as usize].anim_type = 0;
                    json!({"sub_anim":file})
                } else {
                    json!({})
                };
                if let Some(controllers) = entity["animationControllerFiles"].as_array_mut() {
                    for controller in controllers {
                        controller["name"] = Value::Null;
                        controller["legacyUnknownInt"] = json!(0);
                        if controller["hash"].is_null() {
                            controller["hash"] = json!("");
                        }
                    }
                }
                if !entity["model"].is_null() {
                    entity["model"]["modelType"] = json!(0);
                }
            }
        }
        let mut animation_files = Map::new();
        for value in object(&self.descriptor["mainEntity"]["animationFiles"])?.values() {
            animation_files.insert(animation_key(integer(value, "animType")), value.clone());
        }
        self.descriptor["mainEntity"]["animationFiles"] = Value::Object(animation_files);
        let mut textures = Map::new();
        for value in object(&self.descriptor["mainEntity"]["textures"])?.values() {
            let mut value = value.clone();
            normalize_texture(&mut value);
            textures.insert(text(&value, "name").into(), value);
        }
        self.descriptor["mainEntity"]["textures"] = Value::Object(textures);
        for controller in self.descriptor["mainEntity"]["animationControllerFiles"]
            .as_array_mut()
            .ok_or("Invalid controllers")?
        {
            controller["legacyUnknownInt"] = json!(0);
            if controller["name"].is_null() {
                controller["name"] = json!("");
            }
            if controller["hash"].is_null() {
                controller["hash"] = json!("");
            }
        }
        for button in self.descriptor["properties"]["extraAnimationButtons"]
            .as_array_mut()
            .ok_or("Invalid buttons")?
        {
            button
                .as_object_mut()
                .ok_or("Invalid button")?
                .remove("description");
        }
        let mut avatars = Vec::new();
        for author in array(&self.descriptor["metadata"]["authors"])? {
            if !author["avatarImage"].is_null() {
                avatars.push(author["avatarImage"].clone());
            }
        }
        avatars.extend(
            array(&self.descriptor["metadata"]["extraAvatars"])?
                .iter()
                .cloned(),
        );
        for author in self.descriptor["metadata"]["authors"]
            .as_array_mut()
            .ok_or("Invalid authors")?
        {
            author["avatar"] = json!("");
            author["avatarImage"] = Value::Null;
        }
        self.descriptor["metadata"]["extraAvatars"] = json!([]);
        self.assign_avatars(avatars)?;
        let source = &self.descriptor["footer"];
        let version = integer(source, "version");
        self.descriptor["footer"] = if source.is_null() || version == 65535 {
            json!({"version":65535,"unkInt1":0,"rand":"","time":0,"extra":"","unkInt2":0})
        } else {
            let mut value = source.clone();
            if version == 0 {
                value["version"] = json!(65535);
            }
            if integer(&value, "unkInt1") == 0 {
                value["rand"] = json!("");
                value["extra"] = json!("");
                value["unkInt2"] = json!(0);
            }
            value
        };
        Ok(())
    }

    pub fn assign_avatars(&mut self, avatars: Vec<Value>) -> Result<()> {
        let authors = self.descriptor["metadata"]["authors"]
            .as_array_mut()
            .ok_or("Invalid authors")?;
        let mut extra = Vec::new();
        for (i, image) in avatars.into_iter().enumerate() {
            if let Some(author) = authors.get_mut(i) {
                author["avatar"] = image["name"].clone();
                author["avatarImage"] = image;
            } else {
                extra.push(image);
            }
        }
        self.descriptor["metadata"]["extraAvatars"] = Value::Array(extra);
        Ok(())
    }

    pub fn encode(&self, limit: usize) -> Result<Vec<u8>> {
        self.encode_transfer(limit, true)
    }

    /// A hot format32 cache already owns its serialized source outside Rust.
    pub fn encode_runtime(&self, limit: usize) -> Result<Vec<u8>> {
        self.encode_transfer(limit, !self.omit_cache_body)
    }

    /// Cold client loading writes its cache from this compressed frame, without a raw JNI round trip.
    pub fn encode_for_cache(&self, limit: usize) -> Result<Vec<u8>> {
        let serialized = Instant::now();
        let generated;
        let body = if let Some(body) = &self.cache_body {
            body.as_slice()
        } else {
            let mut writer = Writer::new(limit);
            self.write_cache_body(&mut writer)?;
            generated = writer.bytes;
            generated.as_slice()
        };
        let serialized_nanos = self.descriptor["cacheSerializeNanos"]
            .as_u64()
            .unwrap_or_else(|| serialized.elapsed().as_nanos() as u64);
        let compressing = Instant::now();
        let compressed = crate::compressed::encode_standard(body, 3, limit)?;
        let compression_nanos = compressing.elapsed().as_nanos() as u64;
        let mut descriptor = self.descriptor.clone();
        let hashing = Instant::now();
        let mut digest = Sha256::new();
        digest.update(32_i32.to_be_bytes());
        digest.update(body);
        let identity = format!("{:x}", digest.finalize());
        let hash_nanos = hashing.elapsed().as_nanos() as u64;
        descriptor["cacheCompression"] = json!(1);
        descriptor["cacheRawLength"] = json!(body.len());
        descriptor["cacheContentId"] = json!(identity);
        descriptor["cacheSerializeNanos"] = json!(serialized_nanos);
        descriptor["cacheCompressNanos"] = json!(compression_nanos);
        descriptor["cacheContentHashNanos"] = json!(hash_nanos);
        self.encode_loading(limit, &compressed, &descriptor)
    }

    /// Hot normalized caches already retain their immutable source outside Rust.
    pub fn encode_runtime_compact(&self, limit: usize) -> Result<Vec<u8>> {
        if !self.omit_cache_body {
            return self.encode_runtime(limit);
        }
        self.encode_loading(limit, &[], &self.descriptor)
    }

    fn encode_loading(&self, limit: usize, cache: &[u8], descriptor: &Value) -> Result<Vec<u8>> {
        let mut out = Writer::new(limit);
        out.int(TRANSFER_MAGIC)?;
        out.int(self.source_format)?;
        out.array(cache)?;
        out.string(&descriptor.to_string())?;
        out.var(self.assets.len() as i32)?;
        for bytes in &self.assets {
            out.array(bytes)?;
        }
        out.var(self.geometries.len() as i32)?;
        for geometry in &self.geometries {
            out.array(&geometry::encode(geometry, limit)?)?;
        }
        let runtime_animations = self.runtime_animation_indices();
        out.var(self.animations.len() as i32)?;
        for (index, animation) in self.animations.iter().enumerate() {
            // Catalog-only files can be dropped by format32 normalization. They have no
            // corresponding cache entry, so retain their raw data for source consumers.
            let bytes = if runtime_animations.contains(&index) {
                animation::encode_runtime(animation, limit)?
            } else {
                animation::encode_transfer(animation, limit)?
            };
            out.array(&bytes)?;
        }
        Ok(out.bytes)
    }

    fn runtime_animation_indices(&self) -> HashSet<usize> {
        let mut result = HashSet::new();
        let mut entity = |value: &Value| {
            if let Some(files) = value["animationFiles"].as_object() {
                for file in files.values() {
                    result.insert(integer(file, "nativeAnimation") as usize);
                }
            }
        };
        entity(&self.descriptor["mainEntity"]);
        for group in ["vehicles", "projectiles"] {
            if let Some(values) = self.descriptor[group].as_array() {
                for value in values {
                    entity(value);
                }
            }
        }
        result
    }

    fn encode_transfer(&self, limit: usize, include_cache_body: bool) -> Result<Vec<u8>> {
        let mut out = Writer::new(limit);
        out.int(TRANSFER_MAGIC)?;
        out.int(self.source_format)?;
        if !include_cache_body {
            out.array(&[])?;
        } else if let Some(body) = &self.cache_body {
            out.array(body)?;
        } else {
            let mut body = Writer::new(limit);
            self.write_cache_body(&mut body)?;
            out.array(&body.bytes)?;
        }
        out.string(&self.descriptor.to_string())?;
        out.var(self.assets.len() as i32)?;
        for bytes in &self.assets {
            out.array(bytes)?;
        }
        out.var(self.geometries.len() as i32)?;
        for geometry in &self.geometries {
            out.array(&geometry::encode(geometry, limit)?)?;
        }
        out.var(self.animations.len() as i32)?;
        for animation in &self.animations {
            out.array(&animation::encode_transfer(animation, limit)?)?;
        }
        Ok(out.bytes)
    }

    fn asset(&self, value: &Value) -> Result<&[u8]> {
        self.assets
            .get(integer(value, "nativeAsset") as usize)
            .copied()
            .ok_or_else(|| "Invalid asset reference".into())
    }
    fn geometry(&self, writer: &mut Writer, value: &Value) -> Result<()> {
        let geo = self
            .geometries
            .get(integer(value, "nativeGeometry") as usize)
            .ok_or("Invalid geometry reference")?;
        writer.var(geo.bones.len() as i32)?;
        for bone in &geo.bones {
            writer.string(&bone.parent)?;
            writer.var(bone.cubes.len() as i32)?;
            for cube in &bone.cubes {
                writer.var(cube.faces.len() as i32)?;
                for face in &cube.faces {
                    for n in face {
                        writer.float(*n)?;
                    }
                }
                for n in cube.pads {
                    writer.var(n)?;
                }
            }
            writer.string(&bone.name)?;
            for n in bone.pads {
                writer.var(n)?;
            }
            for n in bone.pivot {
                writer.float(n)?;
            }
            for n in bone.rotation {
                writer.float(n)?;
            }
        }
        writer.string(&geo.identifier)?;
        for n in &geo.dimensions[..4] {
            writer.float(*n)?;
        }
        writer.var(geo.offsets.as_ref().map_or(0, Vec::len) as i32)?;
        if let Some(offsets) = &geo.offsets {
            for n in offsets {
                writer.float(*n)?;
            }
        }
        writer.float(geo.dimensions[4])?;
        writer.float(geo.dimensions[5])?;
        writer.var(0)?;
        for n in geo.pads {
            writer.var(n)?;
        }
        Ok(())
    }
    fn animation(&self, writer: &mut Writer, value: &Value) -> Result<()> {
        let file = self
            .animations
            .get(integer(value, "nativeAnimation") as usize)
            .ok_or("Invalid animation reference")?;
        animation::write_binary(writer, file, 32)
    }
    fn image(&self, writer: &mut Writer, value: &Value, named: bool) -> Result<()> {
        if named {
            writer.string(text(value, "name"))?;
        } else {
            writer.string(text(value, "hash"))?;
        }
        writer.array(self.asset(value)?)?;
        writer.var(integer(value, "width"))?;
        writer.var(integer(value, "height"))?;
        writer.var(integer(value, if named { "format" } else { "imageFormat" }))?;
        writer.var(integer(value, "unknownFlag"))
    }
    fn texture(&self, writer: &mut Writer, value: &Value, named: bool) -> Result<()> {
        if named {
            writer.string(text(value, "name"))?;
        }
        self.image(writer, value, false)?;
        let subs = array(&value["subTextures"])?;
        writer.var(subs.len() as i32)?;
        for sub in subs {
            writer.var(integer(sub, "specularType"))?;
            self.image(writer, sub, false)?;
        }
        Ok(())
    }
    fn sub_entities(&self, writer: &mut Writer, group: &str) -> Result<()> {
        let entities = array(&self.descriptor[group])?;
        writer.var(entities.len() as i32)?;
        for entity in entities {
            let files = object(&entity["animationFiles"])?;
            writer.var(files.len() as i32)?;
            for file in files.values() {
                writer.string(text(file, "fileHash"))?;
                self.animation(writer, file)?;
            }
            write_controllers(writer, &entity["animationControllerFiles"], false)?;
            self.texture(
                writer,
                object(&entity["textures"])?
                    .values()
                    .next()
                    .ok_or("Subentity has no texture")?,
                false,
            )?;
            writer.string(text(&entity["model"], "sha256"))?;
            self.geometry(writer, &entity["model"])?;
            write_strings(writer, &entity["matchIds"])?;
        }
        Ok(())
    }
    pub fn write_cache_body(&self, writer: &mut Writer) -> Result<()> {
        for group in ["soundFiles", "functionFiles"] {
            let files = object(&self.descriptor[group])?;
            writer.var(files.len() as i32)?;
            for (name, file) in files {
                writer.string(name)?;
                writer.string(text(file, "hash"))?;
                writer.array(self.asset(file)?)?;
            }
        }
        let languages = object(&self.descriptor["languageFiles"])?;
        writer.var(languages.len() as i32)?;
        for (name, file) in languages {
            writer.string(name)?;
            writer.string(text(file, "hash"))?;
            write_map(writer, &file["data"])?;
        }
        self.sub_entities(writer, "vehicles")?;
        self.sub_entities(writer, "projectiles")?;
        writer.var(1)?;
        let main = &self.descriptor["mainEntity"];
        let animations = object(&main["animationFiles"])?;
        writer.var(animations.len() as i32)?;
        for file in animations.values() {
            writer.var(integer(file, "animType"))?;
            writer.string(text(file, "fileHash"))?;
            self.animation(writer, file)?;
        }
        write_controllers(writer, &main["animationControllerFiles"], true)?;
        let textures = object(&main["textures"])?;
        writer.var(textures.len() as i32)?;
        for texture in textures.values() {
            self.texture(writer, texture, true)?;
        }
        let geometries: Vec<_> = ["mainModel", "armModel"]
            .iter()
            .map(|key| &main[*key])
            .filter(|geo| !geo.is_null())
            .collect();
        writer.var(geometries.len() as i32)?;
        for geometry in geometries {
            writer.var(integer(geometry, "modelType"))?;
            writer.string(text(geometry, "sha256"))?;
            self.geometry(writer, geometry)?;
        }
        self.write_metadata(writer)?;
        let footer = &self.descriptor["footer"];
        let version = integer(footer, "version");
        if footer.is_null() || version == 65535 {
            writer.var(65535)?;
            writer.var(0)?;
            writer.var_long(0)?;
        } else {
            writer.var(if version == 0 { 65535 } else { version })?;
            let flag = integer(footer, "unkInt1");
            writer.var(flag)?;
            if flag != 0 {
                writer.string(text(footer, "rand"))?;
            }
            writer.var_long(footer["time"].as_i64().unwrap_or(0))?;
            if flag != 0 {
                writer.string(text(footer, "extra"))?;
                writer.var(integer(footer, "unkInt2"))?;
            }
        }
        Ok(())
    }
    fn write_metadata(&self, writer: &mut Writer) -> Result<()> {
        let meta = &self.descriptor["metadata"];
        let props = &self.descriptor["properties"];
        writer.string(text(props, "sha256"))?;
        writer.var(1)?;
        for field in ["name", "tips", "licenseType", "licenseDescription"] {
            writer.string(text(meta, field))?;
        }
        let authors = array(&meta["authors"])?;
        writer.var(authors.len() as i32)?;
        for author in authors {
            writer.string(text(author, "name"))?;
            writer.string(text(author, "role"))?;
            write_map(writer, &author["contacts"])?;
            writer.string(text(author, "comment"))?;
        }
        write_map(writer, &meta["links"])?;
        writer.float(number(props, "widthScale"))?;
        writer.float(number(props, "heightScale"))?;
        write_map(writer, &props["extraAnimations"])?;
        let buttons = array(&props["extraAnimationButtons"])?;
        writer.var(buttons.len() as i32)?;
        for button in buttons {
            writer.string(text(button, "id"))?;
            writer.string(text(button, "name"))?;
            writer.var(0)?;
            let forms = array(&button["forms"])?;
            writer.var(forms.len() as i32)?;
            for form in forms {
                for field in ["type", "title", "description", "defaultValue"] {
                    writer.string(text(form, field))?;
                }
                for field in ["step", "min", "max"] {
                    writer.float(number(form, field))?;
                }
                write_map(writer, &form["labels"])?;
            }
        }
        let classes = array(&props["extraAnimationClassifies"])?;
        writer.var(classes.len() as i32)?;
        for class in classes {
            writer.string(text(class, "id"))?;
            write_map(writer, &class["extras"])?;
        }
        writer.string(text(props, "defaultTexture"))?;
        writer.string(text(props, "previewAnimation"))?;
        for field in [
            "isFree",
            "renderLayersFirst",
            "allCutout",
            "disablePreviewRotation",
            "guiNoLighting",
            "mergeMultilineExpr",
        ] {
            writer.var(boolean(props, field) as i32)?;
        }
        writer.string(text(props, "guiForeground"))?;
        writer.string(text(props, "guiBackground"))?;
        let avatars: Vec<_> = authors
            .iter()
            .map(|a| &a["avatarImage"])
            .filter(|a| !a.is_null())
            .chain(array(&meta["extraAvatars"])?)
            .collect();
        writer.var(avatars.len() as i32)?;
        for image in avatars {
            self.image(writer, image, true)?;
        }
        let backgrounds = array(&props["backgroundImages"])?;
        writer.var(backgrounds.len() as i32)?;
        for image in backgrounds {
            self.image(writer, image, true)?;
        }
        Ok(())
    }
}

fn normalize_texture(texture: &mut Value) {
    if texture["hash"].is_null() {
        texture["hash"] = json!("");
    }
    if texture["name"].is_null() {
        texture["name"] = json!("");
    }
    if let Some(subs) = texture["subTextures"].as_array_mut() {
        for sub in subs {
            if sub["hash"].is_null() {
                sub["hash"] = json!("");
            }
        }
    }
}

pub fn animation_key(kind: i32) -> String {
    match kind {
        1 => "main",
        2 => "arm",
        3 => "extra",
        4 => "tac",
        5 => "arrow",
        6 => "carryon",
        7 => "parcool",
        8 => "swem",
        9 => "slashblade",
        10 => "tlm",
        11 => "fp_arm",
        12 => "immersive_melodies",
        13 => "irons_spell_books",
        _ => "unknown",
    }
    .into()
}
fn write_strings(writer: &mut Writer, values: &Value) -> Result<()> {
    if values.is_null() {
        return writer.var(0);
    }
    let values = array(values)?;
    writer.var(values.len() as i32)?;
    for value in values {
        writer.string(value.as_str().unwrap_or(""))?;
    }
    Ok(())
}
fn write_map(writer: &mut Writer, values: &Value) -> Result<()> {
    let values = object(values)?;
    writer.var(values.len() as i32)?;
    for (key, value) in values {
        writer.string(key)?;
        writer.string(value.as_str().unwrap_or(""))?;
    }
    Ok(())
}
fn write_pairs(writer: &mut Writer, values: &Value) -> Result<()> {
    let values = array(values)?;
    writer.var(values.len() as i32)?;
    for value in values {
        writer.string(text(value, "key"))?;
        writer.string(text(value, "value"))?;
    }
    Ok(())
}
pub fn write_controllers(writer: &mut Writer, values: &Value, named: bool) -> Result<()> {
    let files = array(values)?;
    writer.var(files.len() as i32)?;
    for file in files {
        if named {
            writer.string(text(file, "name"))?;
        }
        writer.string(text(file, "hash"))?;
        let controllers = object(&file["controllers"])?;
        writer.var(controllers.len() as i32)?;
        for controller in controllers.values() {
            writer.string(text(controller, "animationName"))?;
            writer.string(text(controller, "initialState"))?;
            let states = array(&controller["states"])?;
            writer.var(states.len() as i32)?;
            for state in states {
                writer.string(text(state, "name"))?;
                write_pairs(writer, &state["animations"])?;
                write_pairs(writer, &state["transitions"])?;
                write_strings(writer, &state["onEntry"])?;
                write_strings(writer, &state["onExit"])?;
                let blends = object(&state["blendTransitions"])?;
                if blends.is_empty() {
                    writer.var(1)?;
                    writer.float(number(state, "blendTransitionValue"))?;
                } else {
                    writer.var(0)?;
                    writer.var(blends.len() as i32)?;
                    for (key, value) in blends {
                        writer.float(key.parse().map_err(|_| "Invalid blend transition time")?)?;
                        writer.float(
                            value
                                .as_f64()
                                .map(|n| n as f32)
                                .or_else(|| value.as_str().and_then(|s| s.parse().ok()))
                                .ok_or("Invalid blend transition value")?,
                        )?;
                    }
                }
                writer.var(boolean(state, "blendViaShortestPath") as i32)?;
                write_strings(writer, &state["soundEffects"])?;
            }
        }
    }
    Ok(())
}
