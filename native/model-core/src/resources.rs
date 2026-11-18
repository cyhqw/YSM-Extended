//! Model resource batches. Java owns filesystem traversal, image decoding and the folder digest.
use crate::{
    animation, geometry,
    model::{self, Model},
    Result,
};
use serde_json::{json, Map, Value};
use sha2::{Digest, Sha256};
use std::collections::HashMap;

#[derive(Clone, Copy)]
pub struct Resource<'a> {
    pub name: &'a str,
    pub data: &'a [u8],
    pub image: [i32; 3],
}

fn text(value: &Value) -> Result<String> {
    match value {
        Value::String(s) => Ok(s.clone()),
        Value::Number(n) => Ok(n.to_string()),
        Value::Bool(b) => Ok(b.to_string()),
        // Gson permits scalar access through a one-element array.
        Value::Array(values) if values.len() == 1 => text(&values[0]),
        _ => Err("Unsupported JSON scalar".into()),
    }
}
fn string(value: &Value, field: &str, default: &str) -> Result<String> {
    value
        .get(field)
        .map(text)
        .transpose()
        .map(|v| v.unwrap_or_else(|| default.into()))
}
fn boolean(value: &Value, field: &str, default: bool) -> Result<bool> {
    match value.get(field) {
        None => Ok(default),
        Some(v) => Ok(text(v)?.eq_ignore_ascii_case("true")),
    }
}
fn float(value: &Value, field: &str, default: f64) -> Result<Value> {
    let value = value
        .get(field)
        .map(|v| {
            text(v)?
                .parse::<f64>()
                .map_err(|_| String::from("Invalid JSON number"))
        })
        .transpose()?
        .unwrap_or(default);
    Ok(model::float_json(value as f32))
}
fn object(value: &Value) -> Result<&Map<String, Value>> {
    value
        .as_object()
        .ok_or_else(|| "Expected JSON object".into())
}
fn parse_json(bytes: &[u8]) -> Result<Value> {
    let value: Value =
        serde_json::from_slice(bytes).map_err(|e| format!("Unsupported JSON syntax: {e}"))?;
    object(&value)?;
    Ok(value)
}
fn string_map(value: Option<&Value>) -> Result<Value> {
    let mut map = Map::new();
    if let Some(values) = value.and_then(Value::as_object) {
        for (key, value) in values {
            map.insert(key.clone(), json!(text(value)?));
        }
    }
    Ok(Value::Object(map))
}
fn string_list(value: Option<&Value>) -> Result<Value> {
    let mut out = Vec::new();
    if let Some(values) = value.and_then(Value::as_array) {
        for value in values {
            out.push(json!(text(value)?));
        }
    }
    Ok(Value::Array(out))
}
fn basename(path: &str) -> String {
    let name = path.rsplit('/').next().unwrap_or(path);
    name.rsplit_once('.').map_or(name, |(name, _)| name).into()
}
fn normalized(path: &str) -> String {
    path.strip_prefix('/').unwrap_or(path).replace('\\', "/")
}
fn hash(data: &[u8]) -> String {
    format!("{:x}", Sha256::digest(data))
}
fn animation_type(key: &str) -> i32 {
    match key {
        "main" => 1,
        "arm" => 2,
        "extra" => 3,
        "tac" => 4,
        "arrow" => 5,
        "carryon" => 6,
        "parcool" => 7,
        "swem" => 8,
        "slashblade" => 9,
        "tlm" => 10,
        "fp.arm" | "fp_arm" => 11,
        "immersive_melodies" => 12,
        "irons_spell_books" => 13,
        _ => 0,
    }
}

struct Batch<'a, 'r> {
    resources: &'r [Resource<'a>],
    lookup: HashMap<String, usize>,
    assets: HashMap<usize, usize>,
    model: Model<'a>,
}
impl<'a, 'r> Batch<'a, 'r> {
    fn resource(&self, path: &str) -> Option<(usize, Resource<'a>)> {
        if path.is_empty() {
            return None;
        }
        self.lookup
            .get(&normalized(path))
            .map(|index| (*index, self.resources[*index]))
    }
    fn asset(&mut self, index: usize) -> usize {
        *self
            .assets
            .entry(index)
            .or_insert_with(|| self.model.add_asset(self.resources[index].data))
    }
    fn image(&mut self, path: &str, name: &str, named: bool) -> Result<Option<Value>> {
        let Some((index, resource)) = self.resource(path) else {
            return Ok(None);
        };
        if resource.image[2] == 0 {
            return Err(format!("Invalid image resource: {path}"));
        }
        let mut value = json!({"nativeAsset":self.asset(index),"width":resource.image[0],"height":resource.image[1],"unknownFlag":1});
        if named {
            value["name"] = json!(name);
            value["format"] = json!(resource.image[2]);
        } else {
            value["hash"] = json!(hash(resource.data));
            value["imageFormat"] = json!(resource.image[2]);
        }
        Ok(Some(value))
    }
    fn geometry(&mut self, path: &str, kind: i32) -> Result<Option<Value>> {
        let Some((_, resource)) = self.resource(path) else {
            return Ok(None);
        };
        let geometry = geometry::parse_json(resource.data, kind)?;
        if !geometry.legacy.is_empty() {
            self.legacy_metadata(&parse_json(geometry.legacy.as_bytes())?, false)?;
        }
        let present = geometry.present;
        Ok(Some(self.model.add_geometry(
            geometry,
            if present { kind } else { 0 },
            if present {
                hash(resource.data)
            } else {
                String::new()
            },
        )))
    }
    fn animation(&mut self, path: &str, kind: i32) -> Result<Option<Value>> {
        let Some((_, resource)) = self.resource(path) else {
            return Ok(None);
        };
        Ok(Some(self.model.add_animation(animation::parse_json(
            resource.data,
            kind,
            hash(resource.data),
        )?)))
    }
    fn texture(&mut self, specification: &Value, name: Option<&str>) -> Result<Option<Value>> {
        let path = if specification.is_object() {
            specification.get("uv").map(text).transpose()?
        } else if specification.is_string()
            || specification.is_number()
            || specification.is_boolean()
        {
            Some(text(specification)?)
        } else {
            None
        };
        let Some(path) = path else {
            return Ok(None);
        };
        let Some(mut texture) = self.image(&path, "", false)? else {
            return Ok(None);
        };
        texture["name"] = json!(name.map(String::from).unwrap_or_else(|| basename(&path)));
        let mut sub_textures = Vec::new();
        for (field, kind) in [("specular", 2), ("normal", 1)] {
            if let Some(value) = specification.get(field) {
                if let Some(mut sub) = self.image(&text(value)?, "", false)? {
                    sub["specularType"] = json!(kind);
                    sub_textures.push(sub);
                }
            }
        }
        texture["subTextures"] = Value::Array(sub_textures);
        Ok(Some(texture))
    }
    fn controller(&mut self, path: &str) -> Result<Option<Value>> {
        let Some((_, resource)) = self.resource(path) else {
            return Ok(None);
        };
        let root = parse_json(resource.data)?;
        Ok(Some(
            json!({"name":basename(path),"hash":hash(resource.data),"legacyUnknownInt":0,"controllers":controllers(&root)?}),
        ))
    }
    fn metadata(&mut self, input: &Value) -> Result<()> {
        object(input)?;
        let mut metadata = model::metadata();
        metadata["name"] = json!(string(input, "name", "")?);
        metadata["tips"] = json!(string(input, "tips", "")?);
        if let Some(license) = input.get("license").filter(|v| v.is_object()) {
            metadata["licenseType"] = json!(string(license, "type", "")?);
            metadata["licenseDescription"] = json!(string(license, "desc", "")?);
        }
        let mut authors = Vec::new();
        if let Some(values) = input.get("authors").and_then(Value::as_array) {
            for value in values.iter().filter(|v| v.is_object()) {
                let mut author = model::author();
                for field in ["name", "role", "comment"] {
                    author[field] = json!(string(value, field, "")?);
                }
                author["contacts"] = string_map(value.get("contact"))?;
                let path = string(value, "avatar", "")?;
                if let Some(image) =
                    self.image(&path, author["name"].as_str().unwrap_or(""), true)?
                {
                    author["avatar"] = json!(path);
                    author["avatarImage"] = image;
                }
                authors.push(author);
            }
        }
        metadata["authors"] = Value::Array(authors);
        metadata["links"] = string_map(input.get("link"))?;
        self.model.descriptor["metadata"] = metadata;
        Ok(())
    }
    fn properties(&mut self, input: &Value) -> Result<()> {
        object(input)?;
        let mut properties = model::properties();
        properties["widthScale"] = float(input, "width_scale", 0.7)?;
        properties["heightScale"] = float(input, "height_scale", 0.7)?;
        for (source, target, default) in [
            ("default_texture", "defaultTexture", "default"),
            ("preview_animation", "previewAnimation", ""),
            ("gui_foreground", "guiForeground", ""),
            ("gui_background", "guiBackground", ""),
        ] {
            properties[target] = json!(string(input, source, default)?);
        }
        for (source, target) in [
            ("free", "isFree"),
            ("render_layers_first", "renderLayersFirst"),
            ("all_cutout", "allCutout"),
            ("disable_preview_rotation", "disablePreviewRotation"),
            ("gui_no_lighting", "guiNoLighting"),
            ("merge_multiline_expr", "mergeMultilineExpr"),
        ] {
            properties[target] = json!(boolean(input, source, false)?);
        }
        properties["extraAnimations"] = string_map(input.get("extra_animation"))?;
        let mut classes = Vec::new();
        if let Some(values) = input
            .get("extra_animation_classify")
            .and_then(Value::as_array)
        {
            for value in values.iter().filter(|v| v.is_object()) {
                classes.push(json!({"id":string(value,"id","")?,"extras":string_map(value.get("extra_animation"))?}));
            }
        }
        properties["extraAnimationClassifies"] = Value::Array(classes);
        let mut buttons = Vec::new();
        if let Some(values) = input
            .get("extra_animation_buttons")
            .and_then(Value::as_array)
        {
            for value in values.iter().filter(|v| v.is_object()) {
                let mut forms = Vec::new();
                if let Some(values) = value.get("config_forms").and_then(Value::as_array) {
                    for value in values.iter().filter(|v| v.is_object()) {
                        forms.push(json!({"type":string(value,"type","")?,"title":string(value,"title","")?,"description":string(value,"description","")?,
                            "defaultValue":string(value,"value","")?,"step":float(value,"step",0.)?,"min":float(value,"min",0.)?,"max":float(value,"max",0.)?,"labels":string_map(value.get("labels"))?}));
                    }
                }
                buttons.push(json!({"id":string(value,"id","")?,"name":string(value,"name","")?,"description":string(value,"description","")?,"forms":forms}));
            }
        }
        properties["extraAnimationButtons"] = Value::Array(buttons);
        let mut backgrounds = Vec::new();
        for (field, id) in [
            ("guiBackground", "gui_background"),
            ("guiForeground", "gui_foreground"),
        ] {
            let path = properties[field].as_str().unwrap_or("");
            if !path.is_empty() {
                let path = if self.resource(path).is_some() {
                    path.to_string()
                } else {
                    format!("background/{id}.png")
                };
                if let Some(image) = self.image(&path, id, true)? {
                    backgrounds.push(image);
                }
            }
        }
        properties["backgroundImages"] = Value::Array(backgrounds);
        self.model.descriptor["properties"] = properties;
        Ok(())
    }
    fn main_entity(&mut self, input: &Value) -> Result<()> {
        object(input)?;
        let mut entity = model::entity();
        if let Some(geometries) = input.get("model").and_then(Value::as_object) {
            for (source, target, kind) in [("main", "mainModel", 1), ("arm", "armModel", 2)] {
                if let Some(path) = geometries.get(source) {
                    if let Some(geometry) = self.geometry(&text(path)?, kind)? {
                        entity[target] = geometry;
                    }
                }
            }
        }
        if let Some(specification) = input.get("texture") {
            let values = if let Some(array) = specification.as_array() {
                array.iter().collect()
            } else {
                vec![specification]
            };
            for value in values {
                if let Some(texture) = self.texture(value, None)? {
                    let name = texture["name"].as_str().unwrap_or("").to_string();
                    entity["textures"][name] = texture;
                }
            }
        }
        if let Some(animations) = input.get("animation").and_then(Value::as_object) {
            for (name, path) in animations {
                if let Some(animation) = self.animation(&text(path)?, animation_type(name))? {
                    entity["animationFiles"][name] = animation;
                }
            }
        }
        let mut files = Vec::new();
        if let Some(paths) = input.get("animation_controllers").and_then(Value::as_array) {
            for path in paths {
                if let Some(controller) = self.controller(&text(path)?)? {
                    files.push(controller);
                }
            }
        }
        entity["animationControllerFiles"] = Value::Array(files);
        self.model.descriptor["mainEntity"] = entity;
        Ok(())
    }
    fn sub_entity(&mut self, input: &Value, index: usize) -> Result<Value> {
        let mut entity = model::sub_entity();
        if let Some(path) = input.get("model") {
            if let Some(geometry) = self.geometry(&text(path)?, 3)? {
                entity["model"] = geometry;
            }
        }
        if let Some(specification) = input.get("texture") {
            let name = format!("base_texture_{index}");
            if let Some(texture) = self.texture(specification, Some(&name))? {
                entity["textures"][name] = texture;
            }
        }
        if let Some(path) = input.get("animation") {
            if let Some(animation) = self.animation(&text(path)?, 3)? {
                entity["animationFiles"]["sub_anim"] = animation;
            }
        }
        if let Some(path) = input.get("controller") {
            if let Some(controller) = self.controller(&text(path)?)? {
                entity["animationControllerFiles"] = json!([controller]);
            }
        }
        Ok(entity)
    }
    fn sub_entities(&mut self, input: &Value) -> Result<Value> {
        let mut entities = Vec::new();
        if let Some(map) = input.as_object() {
            for (name, value) in map.iter().filter(|(_, v)| v.is_object()) {
                let mut entity = self.sub_entity(value, entities.len())?;
                entity["matchIds"] = json!([name]);
                entities.push(entity);
            }
        } else if let Some(values) = input.as_array() {
            for value in values.iter().filter(|v| v.is_object()) {
                let mut entity = self.sub_entity(value, entities.len())?;
                if let Some(matches) = value.get("match") {
                    entity["matchIds"] = if matches.is_array() {
                        string_list(Some(matches))?
                    } else if matches.is_string() || matches.is_number() || matches.is_boolean() {
                        json!([text(matches)?])
                    } else {
                        Value::Null
                    };
                }
                entities.push(entity);
            }
        }
        Ok(Value::Array(entities))
    }
    fn legacy_metadata(&mut self, input: &Value, overwrite: bool) -> Result<()> {
        for (source, target) in [
            ("name", "name"),
            ("tips", "tips"),
            ("license", "licenseDescription"),
        ] {
            if input.get(source).is_some()
                && (overwrite
                    || self.model.descriptor["metadata"][target]
                        .as_str()
                        .unwrap_or("")
                        .is_empty())
            {
                self.model.descriptor["metadata"][target] = json!(string(input, source, "")?);
            }
        }
        if input.get("free").is_some()
            && (overwrite
                || !self.model.descriptor["properties"]["isFree"]
                    .as_bool()
                    .unwrap_or(false))
        {
            self.model.descriptor["properties"]["isFree"] = json!(boolean(input, "free", false)?);
        }
        if let Some(authors) = input.get("authors").and_then(Value::as_array) {
            if overwrite
                || self.model.descriptor["metadata"]["authors"]
                    .as_array()
                    .unwrap()
                    .is_empty()
            {
                self.model.descriptor["metadata"]["authors"] = json!([]);
                for value in authors {
                    let mut author = model::author();
                    author["name"] = json!(text(value)?);
                    self.model.descriptor["metadata"]["authors"]
                        .as_array_mut()
                        .unwrap()
                        .push(author);
                }
            }
        }
        if let Some(extras) = input.get("extra_animation_names").and_then(Value::as_array) {
            if overwrite
                || self.model.descriptor["properties"]["extraAnimations"]
                    .as_object()
                    .unwrap()
                    .is_empty()
            {
                self.model.descriptor["properties"]["extraAnimations"] = json!({});
                for (index, value) in extras.iter().enumerate() {
                    self.model.descriptor["properties"]["extraAnimations"]
                        [format!("extra{index}")] = json!(text(value)?);
                }
            }
        }
        Ok(())
    }
    fn legacy(&mut self) -> Result<()> {
        if self.resource("main.json").is_none() {
            return Err("Legacy model missing main.json".into());
        }
        if self.resource("arm.json").is_none() {
            return Err("Legacy model missing arm.json".into());
        }
        let png: Vec<String> = self
            .resources
            .iter()
            .filter(|r| r.name.ends_with(".png") && !r.name.contains('/'))
            .map(|r| r.name.to_string())
            .collect();
        if !png.iter().any(|name| name != "arrow.png") {
            return Err("Legacy model requires at least one texture.".into());
        }
        let arrow = self.resource("arrow.json").is_some();
        if arrow && !png.iter().any(|name| name == "arrow.png") {
            return Err("arrow.json is present but arrow.png is missing.".into());
        }
        if let Some((_, info)) = self.resource("info.json") {
            // The Java legacy loader keeps successful earlier fields when a later info field is malformed.
            match parse_json(info.data) {
                Ok(info) => {
                    let _ = self.legacy_metadata(&info, true);
                }
                Err(error) if error.starts_with("Unsupported JSON syntax:") => return Err(error),
                Err(_) => (),
            }
        }
        self.model.descriptor["mainEntity"]["mainModel"] = self.geometry("main.json", 1)?.unwrap();
        self.model.descriptor["mainEntity"]["armModel"] = self.geometry("arm.json", 2)?.unwrap();
        for path in png.iter().filter(|p| p.as_str() != "arrow.png") {
            if let Some(texture) = self.texture(&json!(path), None)? {
                let name = texture["name"].as_str().unwrap().to_string();
                self.model.descriptor["mainEntity"]["textures"][name] = texture;
            }
        }
        if let Some(name) = self.model.descriptor["mainEntity"]["textures"]
            .as_object()
            .unwrap()
            .keys()
            .next()
        {
            self.model.descriptor["properties"]["defaultTexture"] = json!(name);
        }
        for key in [
            "main",
            "arm",
            "extra",
            "tac",
            "carryon",
            "slashblade",
            "tlm",
        ] {
            if let Some(animation) =
                self.animation(&format!("{key}.animation.json"), animation_type(key))?
            {
                self.model.descriptor["mainEntity"]["animationFiles"][key] = animation;
            }
        }
        if arrow {
            let mut entity = model::sub_entity();
            entity["matchIds"] = json!(["minecraft:arrow"]);
            entity["model"] = self.geometry("arrow.json", 3)?.unwrap();
            if let Some(texture) = self.texture(&json!("arrow.png"), Some("arrow"))? {
                entity["textures"]["arrow"] = texture;
            }
            if let Some(animation) = self.animation("arrow.animation.json", 5)? {
                entity["animationFiles"]["sub_anim"] = animation;
            }
            self.model.descriptor["projectiles"] = json!([entity]);
        }
        Ok(())
    }
    fn globals(&mut self) -> Result<()> {
        for index in 0..self.resources.len() {
            let resource = self.resources[index];
            let name = resource.name;
            if name.starts_with("sounds/") || name.ends_with(".ogg") {
                self.model.descriptor["soundFiles"][basename(name)] =
                    json!({"hash":hash(resource.data),"nativeAsset":self.asset(index)});
            } else if name.starts_with("lang/") && name.ends_with(".json") {
                let values = match parse_json(resource.data) {
                    Ok(value) => value,
                    Err(error) if error.starts_with("Unsupported JSON syntax:") => {
                        return Err(error)
                    }
                    Err(_) => continue,
                };
                let mut data = Map::new();
                for (key, value) in object(&values)? {
                    if value.is_string() || value.is_number() || value.is_boolean() {
                        data.insert(key.clone(), json!(text(value)?));
                    }
                }
                self.model.descriptor["languageFiles"][&name[5..name.len() - 5]] =
                    json!({"hash":hash(resource.data),"data":data});
            } else if name.starts_with("functions/") && name.ends_with(".molang") {
                self.model.descriptor["functionFiles"][basename(name)] =
                    json!({"hash":hash(resource.data),"nativeAsset":self.asset(index)});
            }
        }
        Ok(())
    }
}

fn pairs(value: Option<&Value>, allow_names: bool) -> Result<Value> {
    let mut pairs = Vec::new();
    if let Some(values) = value.and_then(Value::as_array) {
        for value in values {
            if let Some(map) = value.as_object() {
                for (key, value) in map {
                    pairs.push(json!({"key":key,"value":text(value)?}));
                }
            } else if allow_names && (value.is_string() || value.is_number() || value.is_boolean())
            {
                pairs.push(json!({"key":text(value)?,"value":""}));
            }
        }
    }
    Ok(Value::Array(pairs))
}
fn controllers(root: &Value) -> Result<Value> {
    let mut controllers = Map::new();
    let Some(values) = root.get("animation_controllers") else {
        return Ok(json!({}));
    };
    for (name, value) in object(values)? {
        if !value.is_object() {
            continue;
        }
        let mut states = Vec::new();
        if let Some(values) = value.get("states").and_then(Value::as_object) {
            for (name, value) in values.iter().filter(|(_, v)| v.is_object()) {
                let mut state = json!({"name":name,"animations":pairs(value.get("animations"),true)?,"transitions":pairs(value.get("transitions"),false)?,
                    "onEntry":string_list(value.get("on_entry"))?,"onExit":string_list(value.get("on_exit"))?,"soundEffects":[],
                    "blendTransitionValue":0.0,"blendViaShortestPath":boolean(value,"blend_via_shortest_path",false)?,"blendTransitions":{}});
                if let Some(sounds) = value.get("sound_effects").and_then(Value::as_array) {
                    let mut effects = Vec::new();
                    for sound in sounds {
                        if sound.is_object() {
                            effects.push(json!(string(sound, "effect", "")?));
                        } else if sound.is_string() || sound.is_number() || sound.is_boolean() {
                            effects.push(json!(text(sound)?));
                        }
                    }
                    state["soundEffects"] = Value::Array(effects);
                }
                if let Some(blend) = value
                    .get("blend_transition")
                    .or_else(|| value.get("blend_transitions"))
                {
                    if blend.is_number() {
                        state["blendTransitionValue"] = model::float_json(
                            text(blend)?
                                .parse()
                                .map_err(|_| "Invalid blend transition")?,
                        );
                    } else if let Some(values) = blend.as_object() {
                        // Float keys replace equal narrowed timestamps while retaining insertion order.
                        let mut entries = Vec::<(u32, String, Value)>::new();
                        for (time, value) in values {
                            let time: f32 =
                                time.parse().map_err(|_| "Invalid blend transition time")?;
                            let bits = if time.is_nan() {
                                f32::NAN.to_bits()
                            } else {
                                time.to_bits()
                            };
                            let value = model::float_json(
                                text(value)?
                                    .parse()
                                    .map_err(|_| "Invalid blend transition value")?,
                            );
                            let key = if time.is_nan() {
                                "NaN".into()
                            } else if time.is_infinite() {
                                if time.is_sign_positive() {
                                    "Infinity".into()
                                } else {
                                    "-Infinity".into()
                                }
                            } else {
                                time.to_string()
                            };
                            if let Some(entry) = entries.iter_mut().find(|e| e.0 == bits) {
                                entry.2 = value;
                            } else {
                                entries.push((bits, key, value));
                            }
                        }
                        for (_, key, value) in entries {
                            state["blendTransitions"][key] = value;
                        }
                    }
                }
                states.push(state);
            }
        }
        controllers.insert(name.clone(), json!({"animationName":name,"initialState":string(value,"initial_state","default")?,"states":states}));
    }
    Ok(Value::Object(controllers))
}

pub fn parse<'a>(
    manifest: &[u8],
    resources: &[Resource<'a>],
    folder_hash: &str,
    normalize_cache: bool,
    output_limit: usize,
) -> Result<Vec<u8>> {
    parse_transfer(
        manifest,
        resources,
        folder_hash,
        normalize_cache,
        output_limit,
        false,
    )
}

/// The client loading path consumes a ready compressed cache and compact runtime tables.
pub fn parse_for_loading<'a>(
    manifest: &[u8],
    resources: &[Resource<'a>],
    folder_hash: &str,
    normalize_cache: bool,
    output_limit: usize,
) -> Result<Vec<u8>> {
    parse_transfer(
        manifest,
        resources,
        folder_hash,
        normalize_cache,
        output_limit,
        true,
    )
}

fn parse_transfer<'a>(
    manifest: &[u8],
    resources: &[Resource<'a>],
    folder_hash: &str,
    normalize_cache: bool,
    output_limit: usize,
    loading: bool,
) -> Result<Vec<u8>> {
    let parsing = std::time::Instant::now();
    let mut lookup = HashMap::new();
    for (index, resource) in resources.iter().enumerate() {
        lookup.insert(resource.name.to_string(), index);
    }
    let mut batch = Batch {
        resources,
        lookup,
        assets: HashMap::new(),
        model: Model::new(65535),
    };
    batch.model.output_limit = output_limit;
    batch.model.descriptor["formatVersion"] = json!(65535);
    if manifest.is_empty() {
        batch.legacy()?;
    } else {
        let root = parse_json(manifest)?;
        if let Some(metadata) = root.get("metadata") {
            batch.metadata(metadata)?;
        }
        if let Some(properties) = root.get("properties") {
            batch.properties(properties)?;
        }
        if let Some(files) = root.get("files") {
            object(files)?;
            if let Some(player) = files.get("player") {
                batch.main_entity(player)?;
            }
            for group in ["vehicles", "projectiles"] {
                if let Some(entities) = files.get(group) {
                    batch.model.descriptor[group] = batch.sub_entities(entities)?;
                }
            }
        }
    }
    batch.globals()?;
    batch.model.descriptor["properties"]["sha256"] = json!(folder_hash);
    if normalize_cache {
        // Empty geometry JSON produces an untyped RawGeometry. The Java cache reader
        // rejects that type in the main-model list, so it cannot bypass the cache read.
        for (field, kind) in [("mainModel", 1), ("armModel", 2)] {
            let geometry = &batch.model.descriptor["mainEntity"][field];
            if !geometry.is_null() && model::integer(geometry, "modelType") != kind {
                return Err("Untyped main geometry requires the Java cache path".into());
            }
        }
        batch.model.normalize_for_cache()?;
        batch.model.descriptor["formatVersion"] = json!(32);
    }
    if loading && normalize_cache {
        batch.model.descriptor["nativeParseNanos"] = json!(parsing.elapsed().as_nanos() as u64);
        batch.model.encode_for_cache(output_limit)
    } else {
        batch.model.encode(output_limit)
    }
}
