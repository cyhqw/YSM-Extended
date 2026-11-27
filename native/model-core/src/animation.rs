//! Animation import and static interval preparation. Expressions remain unevaluated strings.
use crate::{
    Result,
    wire::{Reader, Writer},
};
use serde_json::Value;
use std::collections::{HashMap, hash_map::Entry};
use std::hash::{Hash, Hasher};

pub const RAW_MAGIC: i32 = 0x31524159;
pub const PREPARED_MAGIC: i32 = 0x31504159;
pub const RUNTIME_MAGIC: i32 = 0x32524159;

#[derive(Clone, Debug)]
pub enum Scalar {
    Empty,
    Number(f32),
    Expression(String),
}
#[derive(Clone, Debug)]
pub struct Keyframe {
    pub timestamp: f32,
    pub interpolation_mode: i32,
    pub pre: [Scalar; 3],
    pub post: [Scalar; 3],
    pub has_pre: bool,
}
#[derive(Clone, Debug)]
pub struct BoneAnimation {
    pub name: String,
    pub rotation: Vec<Keyframe>,
    pub position: Vec<Keyframe>,
    pub scale: Vec<Keyframe>,
}
#[derive(Clone, Debug)]
pub struct Timeline {
    pub timestamp: f32,
    pub events: Vec<String>,
}
#[derive(Clone, Debug)]
pub struct Sound {
    pub timestamp: f32,
    pub name: String,
}
#[derive(Clone, Debug)]
pub struct Animation {
    pub name: String,
    pub length: f32,
    pub loop_mode: i32,
    pub blend_weight: Option<Scalar>,
    pub unknowns: [i32; 3],
    pub bone_animations: Vec<BoneAnimation>,
    pub timeline: Vec<Timeline>,
    pub sounds: Vec<Sound>,
}
#[derive(Clone, Debug)]
pub struct AnimationFile {
    pub anim_type: i32,
    pub file_hash: String,
    pub animations: Vec<Animation>,
}

fn string(value: &Value) -> Result<String> {
    match value {
        Value::String(s) => Ok(s.clone()),
        Value::Number(n) => Ok(n.to_string()),
        Value::Bool(b) => Ok(b.to_string()),
        _ => Err("Expected animation scalar".into()),
    }
}
fn number(value: &Value) -> Result<f32> {
    string(value)?
        .parse()
        .map_err(|_| "Invalid animation number".into())
}
fn scalar(value: &Value) -> Result<Scalar> {
    if value.is_number() {
        Ok(Scalar::Number(number(value)?))
    } else {
        Ok(Scalar::Expression(string(value)?))
    }
}
fn vector(value: &Value) -> Result<[Scalar; 3]> {
    let mut out = std::array::from_fn(|_| Scalar::Number(0.));
    if value.is_null() {
        return Ok(out);
    }
    if let Some(values) = value.as_array() {
        for (i, value) in values.iter().take(3).enumerate() {
            out[i] = scalar(value)?;
        }
    } else {
        let value = scalar(value)?;
        out = std::array::from_fn(|_| value.clone());
    }
    Ok(out)
}
fn channel(bone: &Value, name: &str) -> Result<Vec<Keyframe>> {
    let Some(value) = bone.get(name) else {
        return Ok(Vec::new());
    };
    let Some(values) = value.as_object() else {
        return Ok(vec![Keyframe {
            timestamp: 0.,
            interpolation_mode: 0,
            pre: std::array::from_fn(|_| Scalar::Empty),
            post: vector(value)?,
            has_pre: false,
        }]);
    };
    // Java sorts the textual timestamps as doubles before narrowing each timestamp to float.
    let mut ordered = Vec::with_capacity(values.len());
    for (key, value) in values {
        let order = key.parse::<f64>().map_err(|_| "Invalid keyframe time")?;
        let time = key.parse::<f32>().map_err(|_| "Invalid keyframe time")?;
        ordered.push((order, time, value));
    }
    ordered.sort_by(|a, b| {
        if a.0.is_nan() {
            if b.0.is_nan() {
                std::cmp::Ordering::Equal
            } else {
                std::cmp::Ordering::Greater
            }
        } else if b.0.is_nan() {
            std::cmp::Ordering::Less
        } else {
            a.0.total_cmp(&b.0)
        }
    });
    let mut frames = Vec::with_capacity(ordered.len());
    for (_, timestamp, value) in ordered {
        let mut frame = Keyframe {
            timestamp,
            interpolation_mode: 0,
            pre: std::array::from_fn(|_| Scalar::Empty),
            post: std::array::from_fn(|_| Scalar::Empty),
            has_pre: false,
        };
        if let Some(object) = value.as_object() {
            frame.interpolation_mode = match object.get("lerp_mode") {
                None => 1,
                Some(mode) => match string(mode)?.as_str() {
                    "catmullrom" => 2,
                    "step" => 1,
                    _ => 0,
                },
            };
            frame.has_pre = object.contains_key("pre") && object.contains_key("post");
            if frame.has_pre {
                frame.pre = vector(&object["pre"])?;
                frame.post = vector(&object["post"])?;
            } else {
                frame.post = vector(
                    object
                        .get("post")
                        .or_else(|| object.get("pre"))
                        .unwrap_or(value),
                )?;
            }
        } else {
            frame.post = vector(value)?;
        }
        frames.push(frame);
    }
    Ok(frames)
}

pub fn parse_json(bytes: &[u8], anim_type: i32, file_hash: String) -> Result<AnimationFile> {
    let root: Value =
        serde_json::from_slice(bytes).map_err(|e| format!("Invalid animation JSON: {e}"))?;
    if !root.is_object() {
        return Err("Expected animation object".into());
    }
    let mut file = AnimationFile {
        anim_type,
        file_hash,
        animations: Vec::new(),
    };
    let Some(animations) = root.get("animations") else {
        return Ok(file);
    };
    for (name, value) in animations.as_object().ok_or("Expected animations object")? {
        if !value.is_object() {
            continue;
        }
        let mut animation = Animation {
            name: name.clone(),
            length: value
                .get("animation_length")
                .map(|v| {
                    string(v)?
                        .parse::<f64>()
                        .map(|v| v as f32)
                        .map_err(|_| String::from("Invalid animation length"))
                })
                .transpose()?
                .unwrap_or(f32::INFINITY),
            loop_mode: match value.get("loop") {
                None => 2,
                Some(v) => match string(v)?.as_str() {
                    "true" => 1,
                    "hold_on_last_frame" => 3,
                    _ => 0,
                },
            },
            blend_weight: value.get("blend_weight").map(scalar).transpose()?,
            unknowns: [0; 3],
            bone_animations: Vec::new(),
            timeline: Vec::new(),
            sounds: Vec::new(),
        };
        if let Some(bones) = value.get("bones").and_then(Value::as_object) {
            for (name, bone) in bones {
                if !bone.is_object() {
                    continue;
                }
                animation.bone_animations.push(BoneAnimation {
                    name: name.clone(),
                    rotation: channel(bone, "rotation")?,
                    position: channel(bone, "position")?,
                    scale: channel(bone, "scale")?,
                });
            }
        }
        if let Some(events) = value.get("timeline").and_then(Value::as_object) {
            for (time, event) in events {
                let events = if let Some(values) = event.as_array() {
                    values.iter().map(string).collect::<Result<Vec<_>>>()?
                } else {
                    vec![string(event)?]
                };
                animation.timeline.push(Timeline {
                    timestamp: time.parse().map_err(|_| "Invalid timeline time")?,
                    events,
                });
            }
        }
        if let Some(sounds) = value.get("sound_effects").and_then(Value::as_object) {
            for (time, sound) in sounds {
                if !sound.is_object() {
                    return Err("Expected sound effect object".into());
                }
                animation.sounds.push(Sound {
                    timestamp: time.parse().map_err(|_| "Invalid sound time")?,
                    name: sound
                        .get("effect")
                        .map(string)
                        .transpose()?
                        .unwrap_or_default(),
                });
            }
        }
        file.animations.push(animation);
    }
    Ok(file)
}

pub fn read_scalar(reader: &mut Reader<'_>) -> Result<Scalar> {
    match reader.byte()? {
        1 => Ok(Scalar::Number(reader.float()?)),
        2 => Ok(Scalar::Expression(reader.string()?)),
        _ => Ok(Scalar::Empty),
    }
}
pub fn write_scalar(writer: &mut Writer, scalar: &Scalar) -> Result<()> {
    match scalar {
        Scalar::Empty => writer.raw(&[0]),
        Scalar::Number(number) => {
            writer.raw(&[1])?;
            writer.float(*number)
        }
        Scalar::Expression(expression) => {
            writer.raw(&[2])?;
            writer.string(expression)
        }
    }
}
fn write_content_scalar(writer: &mut Writer, scalar: &Scalar, binary: bool) -> Result<()> {
    if binary && matches!(scalar, Scalar::Empty) {
        return Err("Unsupported empty animation value in cache serialization".into());
    }
    write_scalar(writer, scalar)
}
fn read_vector(reader: &mut Reader<'_>) -> Result<[Scalar; 3]> {
    Ok([
        read_scalar(reader)?,
        read_scalar(reader)?,
        read_scalar(reader)?,
    ])
}
fn read_channel(reader: &mut Reader<'_>, ticks: bool) -> Result<Vec<Keyframe>> {
    let count = reader.count()?;
    let mut frames = Vec::with_capacity(count);
    for _ in 0..count {
        let time = reader.float()?;
        let timestamp = if ticks { time / 20. } else { time };
        let interpolation_mode = reader.var()?;
        let first = read_vector(reader)?;
        let has_pre = reader.var()? > 0;
        let (pre, post) = if has_pre {
            (first, read_vector(reader)?)
        } else {
            (std::array::from_fn(|_| Scalar::Empty), first)
        };
        frames.push(Keyframe {
            timestamp,
            interpolation_mode,
            pre,
            post,
            has_pre,
        });
    }
    Ok(frames)
}
fn write_channel(writer: &mut Writer, frames: &[Keyframe], ticks: bool) -> Result<()> {
    writer.var(frames.len() as i32)?;
    for frame in frames {
        writer.float(if ticks {
            frame.timestamp * 20.
        } else {
            frame.timestamp
        })?;
        writer.var(frame.interpolation_mode)?;
        for scalar in if frame.has_pre {
            &frame.pre
        } else {
            &frame.post
        } {
            write_content_scalar(writer, scalar, ticks)?;
        }
        writer.var(frame.has_pre as i32)?;
        if frame.has_pre {
            for scalar in &frame.post {
                write_content_scalar(writer, scalar, ticks)?;
            }
        }
    }
    Ok(())
}

/// Reads the existing YSM animation file content; type/hash are supplied by its container.
pub fn read_binary(
    reader: &mut Reader<'_>,
    format: i32,
    anim_type: i32,
    file_hash: String,
) -> Result<AnimationFile> {
    read_content(reader, format, anim_type, file_hash, true)
}
fn read_content(
    reader: &mut Reader<'_>,
    format: i32,
    anim_type: i32,
    file_hash: String,
    ticks: bool,
) -> Result<AnimationFile> {
    let count = reader.count()?;
    let mut animations = Vec::<Animation>::with_capacity(count);
    let mut animation_indices = HashMap::new();
    for _ in 0..count {
        let name = reader.string()?;
        let time = reader.float()?;
        let length = if ticks { time / 20. } else { time };
        let loop_mode = reader.var()?;
        let mut unknowns = [0; 3];
        let mut blend_weight = None;
        if format > 9 {
            unknowns[0] = reader.var()?;
            unknowns[1] = reader.var()?;
            for _ in 0..reader.count()? {
                let value = read_scalar(reader)?;
                if !matches!(value, Scalar::Empty) {
                    blend_weight = Some(value);
                }
            }
            unknowns[2] = reader.var()?;
        }
        let mut bone_animations = Vec::new();
        for _ in 0..reader.count()? {
            bone_animations.push(BoneAnimation {
                name: reader.string()?,
                rotation: read_channel(reader, ticks)?,
                position: read_channel(reader, ticks)?,
                scale: read_channel(reader, ticks)?,
            });
        }
        let mut timeline = Vec::new();
        for _ in 0..reader.count()? {
            let mut events = Vec::new();
            for _ in 0..reader.count()? {
                events.push(reader.string()?);
            }
            let time = reader.float()?;
            timeline.push(Timeline {
                timestamp: if ticks { time / 20. } else { time },
                events,
            });
        }
        let mut sounds = Vec::new();
        if format > 9 {
            for _ in 0..reader.count()? {
                let name = reader.string()?;
                let time = reader.float()?;
                sounds.push(Sound {
                    name,
                    timestamp: if ticks { time / 20. } else { time },
                });
            }
        }
        let animation = Animation {
            name: name.clone(),
            length,
            loop_mode,
            blend_weight,
            unknowns,
            bone_animations,
            timeline,
            sounds,
        };
        // LinkedHashMap replaces duplicate names without changing their first insertion position.
        if let Some(index) = animation_indices.get(&name) {
            animations[*index] = animation;
        } else {
            animation_indices.insert(name, animations.len());
            animations.push(animation);
        }
    }
    Ok(AnimationFile {
        anim_type,
        file_hash,
        animations,
    })
}
pub fn write_binary(writer: &mut Writer, file: &AnimationFile, format: i32) -> Result<()> {
    write_content(writer, file, format, true)
}
fn write_content(
    writer: &mut Writer,
    file: &AnimationFile,
    format: i32,
    ticks: bool,
) -> Result<()> {
    writer.var(file.animations.len() as i32)?;
    for animation in &file.animations {
        writer.string(&animation.name)?;
        writer.float(if ticks {
            animation.length * 20.
        } else {
            animation.length
        })?;
        writer.var(animation.loop_mode)?;
        if format > 9 {
            writer.var(animation.unknowns[0])?;
            writer.var(animation.unknowns[1])?;
            writer.var(animation.blend_weight.is_some() as i32)?;
            if let Some(blend) = &animation.blend_weight {
                write_content_scalar(writer, blend, ticks)?;
            }
            writer.var(animation.unknowns[2])?;
        }
        writer.var(animation.bone_animations.len() as i32)?;
        for bone in &animation.bone_animations {
            writer.string(&bone.name)?;
            write_channel(writer, &bone.rotation, ticks)?;
            write_channel(writer, &bone.position, ticks)?;
            write_channel(writer, &bone.scale, ticks)?;
        }
        writer.var(animation.timeline.len() as i32)?;
        for event in &animation.timeline {
            writer.var(event.events.len() as i32)?;
            for text in &event.events {
                writer.string(text)?;
            }
            writer.float(if ticks {
                event.timestamp * 20.
            } else {
                event.timestamp
            })?;
        }
        if format > 9 {
            writer.var(animation.sounds.len() as i32)?;
            for sound in &animation.sounds {
                writer.string(&sound.name)?;
                writer.float(if ticks {
                    sound.timestamp * 20.
                } else {
                    sound.timestamp
                })?;
            }
        }
    }
    Ok(())
}

pub fn read_raw(reader: &mut Reader<'_>) -> Result<AnimationFile> {
    if reader.int()? != RAW_MAGIC {
        return Err("Unsupported animation transfer version".into());
    }
    let anim_type = reader.var()?;
    let file_hash = reader.string()?;
    read_content(reader, 32, anim_type, file_hash, false)
}
pub fn write_raw(writer: &mut Writer, file: &AnimationFile) -> Result<()> {
    writer.int(RAW_MAGIC)?;
    writer.var(file.anim_type)?;
    writer.string(&file.file_hash)?;
    write_content(writer, file, 32, false)
}

/// Match the format32 writer followed by its reader, exactly once and before runtime preparation.
pub fn normalize_for_cache(file: &mut AnimationFile) {
    let seconds = |value: f32| (value * 20.) / 20.;
    for animation in &mut file.animations {
        animation.length = seconds(animation.length);
        for bone in &mut animation.bone_animations {
            for channel in [&mut bone.rotation, &mut bone.position, &mut bone.scale] {
                for frame in channel {
                    frame.timestamp = seconds(frame.timestamp);
                }
            }
        }
        for event in &mut animation.timeline {
            event.timestamp = seconds(event.timestamp);
        }
        for sound in &mut animation.sounds {
            sound.timestamp = seconds(sound.timestamp);
        }
    }
}

#[derive(Eq, PartialEq)]
struct VectorKey {
    numbers: [u32; 3],
    expressions: [i32; 3],
    rotation: bool,
}
impl VectorKey {
    fn new<'a>(
        values: &'a [Scalar; 3],
        rotation: bool,
        mut string_index: impl FnMut(&'a str) -> i32,
    ) -> Self {
        let mut numbers = [0u32; 3];
        let mut expressions = [-1; 3];
        for (axis, scalar) in values.iter().enumerate() {
            let mut number = 0.;
            match scalar {
                Scalar::Number(value) => number = *value,
                Scalar::Expression(text) => expressions[axis] = string_index(text),
                Scalar::Empty => (),
            }
            if rotation {
                // Math.toRadians promotes the float to double and narrows after multiplication.
                number = ((number as f64) * (std::f64::consts::PI / 180.)) as f32;
                if axis != 2 {
                    number = -number;
                }
            }
            numbers[axis] = if number.is_nan() {
                f32::NAN.to_bits()
            } else {
                number.to_bits()
            };
        }
        Self {
            numbers,
            expressions,
            rotation,
        }
    }
}
impl Hash for VectorKey {
    fn hash<H: Hasher>(&self, state: &mut H) {
        // Fixed-width fields need no slice-length prefixes. Keep HashMap's
        // randomized hasher while supplying the complete key in one write.
        let mut bytes = [0u8; 25];
        for i in 0..3 {
            bytes[i * 4..i * 4 + 4].copy_from_slice(&self.numbers[i].to_le_bytes());
            bytes[12 + i * 4..16 + i * 4].copy_from_slice(&self.expressions[i].to_le_bytes());
        }
        bytes[24] = self.rotation as u8;
        state.write(&bytes);
    }
}

struct Preparation<'a> {
    strings: Vec<&'a str>,
    string_indices: HashMap<&'a str, i32>,
    vectors: Vec<VectorKey>,
    vector_indices: HashMap<VectorKey, i32>,
}
impl<'a> Preparation<'a> {
    fn collect_vector(&mut self, values: &'a [Scalar; 3], rotation: bool) {
        let key = VectorKey::new(values, rotation, |text| {
            *self.string_indices.entry(text).or_insert_with(|| {
                let index = self.strings.len() as i32;
                self.strings.push(text);
                index
            })
        });
        if let Entry::Vacant(entry) = self.vector_indices.entry(key) {
            let index = self.vectors.len() as i32;
            self.vectors.push(VectorKey {
                numbers: entry.key().numbers,
                expressions: entry.key().expressions,
                rotation,
            });
            entry.insert(index);
        }
    }

    fn write_channel(
        &self,
        writer: &mut Writer,
        frames: &[Keyframe],
        rotation: bool,
    ) -> Result<()> {
        writer.var(frames.len() as i32)?;
        let vector_index = |values: &[Scalar; 3]| {
            let key = VectorKey::new(values, rotation, |text| self.string_indices[text]);
            self.vector_indices[&key]
        };
        let mut points = frames
            .iter()
            .map(|frame| {
                let (pre, post) = if frame.has_pre {
                    (vector_index(&frame.pre), vector_index(&frame.post))
                } else {
                    let post = vector_index(&frame.post);
                    (post, post)
                };
                (frame, pre, post)
            })
            .peekable();
        let Some((mut previous, first_pre, first_post)) = points.next() else {
            return Ok(());
        };
        writer.var(0)?;
        writer.float(0.)?;
        writer.float(previous.timestamp * 20.)?;
        for point in [first_pre, first_pre, first_pre, first_pre, first_post] {
            writer.var(point)?;
        }
        let mut left = first_post;
        let mut begin = first_post;
        while let Some((frame, pre, post)) = points.next() {
            let start = previous.timestamp * 20.;
            let duration = frame.timestamp * 20. - start;
            // Step is intentionally linear in the existing Java mapper; do not invent step sampling.
            let catmull = frame.interpolation_mode == 2 || previous.interpolation_mode == 2;
            let right = points.peek().map_or(pre, |&(_, next_pre, _)| next_pre);
            writer.var(if catmull { 2 } else { 1 })?;
            writer.float(start)?;
            writer.float(duration)?;
            for point in [left, begin, pre, right, post] {
                writer.var(point)?;
            }
            left = begin;
            begin = post;
            previous = frame;
        }
        Ok(())
    }
}

/// Versioned, contiguous descriptors consumed by Java without re-sorting or deriving intervals.
pub fn write_prepared(writer: &mut Writer, file: &AnimationFile) -> Result<()> {
    let mut preparation = Preparation {
        strings: Vec::new(),
        string_indices: HashMap::new(),
        vectors: Vec::new(),
        vector_indices: HashMap::new(),
    };
    const MIN_DESCRIPTOR_BYTES: usize = 1 + 2 * size_of::<f32>() + 5;
    let mut remaining = writer.remaining();
    for animation in &file.animations {
        for bone in &animation.bone_animations {
            for (frames, rotation) in [
                (&bone.rotation, true),
                (&bone.position, false),
                (&bone.scale, false),
            ] {
                remaining = remaining
                    .checked_sub(frames.len().saturating_mul(MIN_DESCRIPTOR_BYTES))
                    .ok_or("Native model output exceeds loading budget")?;
                for frame in frames {
                    if frame.has_pre {
                        preparation.collect_vector(&frame.pre, rotation);
                    }
                    preparation.collect_vector(&frame.post, rotation);
                }
            }
        }
    }
    writer.int(PREPARED_MAGIC)?;
    writer.var(preparation.strings.len() as i32)?;
    for text in &preparation.strings {
        writer.string(text)?;
    }
    writer.var(preparation.vectors.len() as i32)?;
    for vector in &preparation.vectors {
        for number in vector.numbers {
            writer.int(number as i32)?;
        }
        for expression in vector.expressions {
            writer.var(expression + 1)?;
        }
        writer.var(vector.rotation as i32)?;
    }
    writer.var(file.animations.len() as i32)?;
    for animation in &file.animations {
        writer.string(&animation.name)?;
        writer.float(animation.length * 20.)?;
        writer.var(animation.bone_animations.len() as i32)?;
        for bone in &animation.bone_animations {
            preparation.write_channel(writer, &bone.rotation, true)?;
            preparation.write_channel(writer, &bone.position, false)?;
            preparation.write_channel(writer, &bone.scale, false)?;
        }
        writer.var(animation.timeline.len() as i32)?;
        for event in &animation.timeline {
            writer.float(event.timestamp * 20.)?;
        }
        writer.var(animation.sounds.len() as i32)?;
        for sound in &animation.sounds {
            writer.float(sound.timestamp * 20.)?;
        }
    }
    Ok(())
}

pub fn encode_transfer(file: &AnimationFile, limit: usize) -> Result<Vec<u8>> {
    let mut writer = Writer::new(limit);
    write_raw(&mut writer, file)?;
    write_prepared(&mut writer, file)?;
    Ok(writer.bytes)
}

/// Runtime metadata and prepared intervals, without a second copy of source keyframes.
/// The enclosing model cache retains the source bytes for Java fallback and serialization.
pub fn encode_runtime(file: &AnimationFile, limit: usize) -> Result<Vec<u8>> {
    let mut writer = Writer::new(limit);
    writer.int(RUNTIME_MAGIC)?;
    writer.var(file.anim_type)?;
    writer.string(&file.file_hash)?;
    writer.var(file.animations.len() as i32)?;
    for animation in &file.animations {
        writer.string(&animation.name)?;
        writer.float(animation.length)?;
        writer.var(animation.loop_mode)?;
        writer.var(animation.unknowns[0])?;
        writer.var(animation.unknowns[1])?;
        writer.var(animation.blend_weight.is_some() as i32)?;
        if let Some(blend) = &animation.blend_weight {
            write_scalar(&mut writer, blend)?;
        }
        writer.var(animation.unknowns[2])?;
        writer.var(animation.bone_animations.len() as i32)?;
        for bone in &animation.bone_animations {
            writer.string(&bone.name)?;
        }
        writer.var(animation.timeline.len() as i32)?;
        for event in &animation.timeline {
            writer.var(event.events.len() as i32)?;
            for text in &event.events {
                writer.string(text)?;
            }
            writer.float(event.timestamp)?;
        }
        writer.var(animation.sounds.len() as i32)?;
        for sound in &animation.sounds {
            writer.string(&sound.name)?;
            writer.float(sound.timestamp)?;
        }
    }
    write_prepared(&mut writer, file)?;
    Ok(writer.bytes)
}
