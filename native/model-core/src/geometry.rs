use crate::{math::*, wire::*, Result};
use serde_json::Value;

pub struct Geometry {
    pub present: bool,
    pub identifier: String,
    pub dimensions: [f32; 6],
    pub offsets: Option<Vec<f32>>,
    pub pads: [i32; 3],
    pub bones: Vec<Bone>,
    pub legacy: String,
}
pub struct Bone {
    pub name: String,
    pub parent: String,
    pub pivot: [f32; 3],
    pub rotation: [f32; 3],
    pub pads: [i32; 5],
    pub cubes: Vec<Cube>,
}
pub struct Cube {
    pub faces: Vec<[f32; 23]>,
    pub pads: [i32; 3],
}

/// Match the Java resolver: first index by name, last parent declaration by name.
/// Storage indices stay unchanged; calculations use a separate topological order.
pub fn hierarchy(bones: &[Bone]) -> Result<(Vec<i32>, Vec<i32>, Vec<i32>)> {
    let mut names = std::collections::HashMap::new();
    let mut parent_names = std::collections::HashMap::new();
    for (i, bone) in bones.iter().enumerate() {
        names.entry(&bone.name).or_insert(i as i32);
        parent_names.insert(&bone.name, &bone.parent);
    }
    let parents: Vec<i32> = bones
        .iter()
        .map(|bone| {
            let parent = parent_names[&bone.name];
            if parent.is_empty() {
                -1
            } else {
                names.get(parent).copied().unwrap_or(-1)
            }
        })
        .collect();
    let mut visited = vec![0u8; bones.len()];
    let mut order = Vec::with_capacity(bones.len());
    for start in 0..bones.len() {
        let mut current = start as i32;
        let mut path = Vec::new();
        while current != -1 && visited[current as usize] == 0 {
            visited[current as usize] = 1;
            path.push(current);
            current = parents[current as usize];
        }
        if current != -1 && visited[current as usize] == 1 {
            return Err(format!("Cyclic bone hierarchy at index {current}"));
        }
        for index in path.into_iter().rev() {
            visited[index as usize] = 2;
            order.push(index);
        }
    }
    let mut parts = vec![0; bones.len()];
    for index in &order {
        let i = *index as usize;
        parts[i] = match bones[i].name.as_str() {
            "LeftArm" => 1,
            "RightArm" => 2,
            "Background" => 3,
            _ => {
                if parents[i] == -1 {
                    0
                } else {
                    parts[parents[i] as usize]
                }
            }
        };
    }
    Ok((parents, parts, order))
}

fn text(v: &Value, key: &str, default: &str) -> Result<String> {
    match v.get(key) {
        None => Ok(default.into()),
        Some(Value::String(s)) => Ok(s.clone()),
        Some(Value::Bool(b)) => Ok(b.to_string()),
        Some(Value::Number(n)) => Ok(n.to_string()),
        _ => Err(format!("Invalid string: {key}")),
    }
}
fn number(v: &Value, key: &str, default: f32) -> Result<f32> {
    match v.get(key) {
        None => Ok(default),
        Some(Value::Number(n)) => Ok(n.as_f64().ok_or("Invalid number")? as f32),
        Some(Value::String(s)) => s
            .parse::<f64>()
            .map(|n| n as f32)
            .map_err(|_| format!("Invalid number: {key}")),
        _ => Err(format!("Invalid number: {key}")),
    }
}
fn scalar(v: &Value) -> Result<f32> {
    match v {
        Value::Number(n) => n
            .to_string()
            .parse::<f32>()
            .map_err(|_| "Invalid number".into()),
        Value::String(s) => s.parse().map_err(|_| "Invalid number".into()),
        _ => Err("Invalid number".into()),
    }
}
fn boolean(v: &Value, key: &str, default: bool) -> Result<bool> {
    match v.get(key) {
        None => Ok(default),
        Some(Value::Bool(b)) => Ok(*b),
        Some(Value::String(s)) => Ok(s.eq_ignore_ascii_case("true")),
        _ => Err(format!("Invalid boolean: {key}")),
    }
}
fn array<const N: usize>(v: &Value, key: &str) -> Result<[f32; N]> {
    let mut out = [0.; N];
    if let Some(a) = v.get(key) {
        for (i, x) in a
            .as_array()
            .ok_or("Expected numeric array")?
            .iter()
            .take(N)
            .enumerate()
        {
            out[i] = scalar(x)?;
        }
    }
    Ok(out)
}
fn empty() -> Geometry {
    Geometry {
        present: false,
        identifier: String::new(),
        dimensions: [64., 64., 0., 0., 0., 0.],
        offsets: None,
        pads: [0; 3],
        bones: Vec::new(),
        legacy: String::new(),
    }
}
fn radians(v: f32) -> f32 {
    ((v as f64) * (std::f64::consts::PI / 180.)) as f32
}

pub fn parse_json(bytes: &[u8], model_type: i32) -> Result<Geometry> {
    let root: Value =
        serde_json::from_slice(bytes).map_err(|e| format!("Invalid geometry JSON: {e}"))?;
    if !root.is_object() {
        return Err("Expected geometry object".into());
    }
    let mut geo = empty();
    let Some(geometries) = root.get("minecraft:geometry") else {
        return Ok(geo);
    };
    let geometries = geometries.as_array().ok_or("Expected geometry array")?;
    let Some(g) = geometries.first() else {
        return Ok(geo);
    };
    if !g.is_object() {
        return Err("Expected geometry entry object".into());
    }
    geo.present = true;
    geo.dimensions[4] = 0.7;
    geo.dimensions[5] = 0.7;
    if let Some(d) = g.get("description") {
        if !d.is_object() {
            return Err("Expected geometry description object".into());
        }
        geo.identifier = text(d, "identifier", "")?;
        geo.dimensions = [
            number(d, "texture_height", 64.)?,
            number(d, "texture_width", 64.)?,
            number(d, "visible_bounds_height", 0.)?,
            number(d, "visible_bounds_width", 0.)?,
            0.7,
            0.7,
        ];
        let mut offsets = Vec::new();
        if let Some(a) = d.get("visible_bounds_offset").and_then(Value::as_array) {
            for x in a {
                offsets.push(scalar(x)?);
            }
        }
        geo.offsets = Some(offsets);
        if model_type == 1 {
            if let Some(meta) = d.get("ysm_extra_info") {
                if !meta.is_object() {
                    return Err("Expected legacy metadata object".into());
                }
                geo.legacy = meta.to_string();
            }
        }
    }
    if let Some(bones) = g.get("bones").and_then(Value::as_array) {
        for b in bones.iter().filter(|v| v.is_object()) {
            for key in ["pivot", "rotation"] {
                if let Some(v) = b.get(key) {
                    if v.as_array().is_none_or(|a| a.len() < 3) {
                        return Err(format!("Incomplete bone {key}"));
                    }
                }
            }
            let mut pivot = array(b, "pivot")?;
            if b.get("pivot").is_some() {
                pivot[0] = -pivot[0];
            }
            let r: [f32; 3] = array(b, "rotation")?;
            let mut bone = Bone {
                name: text(b, "name", "")?,
                parent: text(b, "parent", "")?,
                pivot,
                rotation: if b.get("rotation").is_some() {
                    [-radians(r[0]), -radians(r[1]), radians(r[2])]
                } else {
                    [0.; 3]
                },
                pads: [0; 5],
                cubes: Vec::new(),
            };
            let inflate = number(b, "inflate", 0.)?;
            let mirror = boolean(b, "mirror", false)?;
            if let Some(cubes) = b.get("cubes").and_then(Value::as_array) {
                for c in cubes.iter().filter(|v| v.is_object()) {
                    let inf = c.get("inflate").map(scalar).transpose()?.unwrap_or(inflate);
                    let mir = boolean(c, "mirror", mirror)?;
                    let o: [f32; 3] = array(c, "origin")?;
                    let s: [f32; 3] = array(c, "size")?;
                    let x = -o[0] - s[0] - inf;
                    let y = o[1] - inf;
                    let z = o[2] - inf;
                    let w = s[0] + inf * 2.;
                    let h = s[1] + inf * 2.;
                    let d = s[2] + inf * 2.;
                    let mut m = identity();
                    if c.get("rotation").is_some() || c.get("pivot").is_some() {
                        let p: [f32; 3] = array(c, "pivot")?;
                        let r: [f32; 3] = array(c, "rotation")?;
                        translate(&mut m, -p[0] / 16., p[1] / 16., p[2] / 16.);
                        rotate(&mut m, 2, radians(r[2]));
                        rotate(&mut m, 1, -radians(r[1]));
                        rotate(&mut m, 0, -radians(r[0]));
                        translate(&mut m, p[0] / 16., -p[1] / 16., -p[2] / 16.);
                    }
                    let n = normal(&m);
                    let (x1, x2, y1, y2, z1, z2) = (
                        x / 16.,
                        (x + w) / 16.,
                        y / 16.,
                        (y + h) / 16.,
                        z / 16.,
                        (z + d) / 16.,
                    );
                    let p = [
                        [x1, y1, z1],
                        [x1, y1, z2],
                        [x1, y2, z1],
                        [x1, y2, z2],
                        [x2, y1, z1],
                        [x2, y1, z2],
                        [x2, y2, z1],
                        [x2, y2, z2],
                    ];
                    let corners = [
                        [2, 6, 4, 0],
                        [7, 3, 1, 5],
                        [6, 7, 5, 4],
                        [3, 2, 0, 1],
                        [3, 7, 6, 2],
                        [0, 4, 5, 1],
                    ];
                    let normals = [
                        [0., 0., -1.],
                        [0., 0., 1.],
                        [1., 0., 0.],
                        [-1., 0., 0.],
                        [0., 1., 0.],
                        [0., -1., 0.],
                    ];
                    let names = ["north", "south", "east", "west", "up", "down"];
                    let mut cube = Cube {
                        faces: Vec::new(),
                        pads: [0; 3],
                    };
                    if let Some(uv) = c.get("uv") {
                        let box_uv = if uv.is_array() {
                            let a = uv.as_array().unwrap();
                            if a.len() < 2 {
                                return Err("Incomplete box UV".into());
                            };
                            Some([scalar(&a[0])?, scalar(&a[1])?])
                        } else {
                            None
                        };
                        for f in 0..6 {
                            let uvf = if mir && f == 2 {
                                3
                            } else if mir && f == 3 {
                                2
                            } else {
                                f
                            };
                            let [u, v, uw, vh] = if let Some([u, v]) = box_uv {
                                let dx = s[0].floor();
                                let dy = s[1].floor();
                                let dz = s[2].floor();
                                [
                                    [u + dz, v + dz, dx, dy],
                                    [u + dz + dx + dz, v + dz, dx, dy],
                                    [u, v + dz, dz, dy],
                                    [u + dz + dx, v + dz, dz, dy],
                                    [u + dz, v, dx, dz],
                                    [u + dz + dx, v + dz, dx, -dz],
                                ][uvf]
                            } else if let Some(face) = uv.get(names[uvf]) {
                                if !face.is_object() {
                                    return Err("Expected UV face object".into());
                                }
                                let a: [f32; 2] = array(face, "uv")?;
                                let b: [f32; 2] = array(face, "uv_size")?;
                                [a[0], a[1], b[0], b[1]]
                            } else {
                                continue;
                            };
                            let mut u0 = u / geo.dimensions[1];
                            let mut u1 = (u + uw) / geo.dimensions[1];
                            let v0 = v / geo.dimensions[0];
                            let v1 = (v + vh) / geo.dimensions[0];
                            if !mir {
                                std::mem::swap(&mut u0, &mut u1);
                            }
                            let mut face = [0.; 23];
                            face[..3].copy_from_slice(&direction(&n, normals[f]));
                            for k in 0..4 {
                                face[3 + k * 5..6 + k * 5]
                                    .copy_from_slice(&point(&m, p[corners[f][k]]));
                                face[6 + k * 5] = [u0, u1, u1, u0][k];
                                face[7 + k * 5] = [v0, v0, v1, v1][k];
                            }
                            cube.faces.push(face);
                        }
                    }
                    bone.cubes.push(cube);
                }
            }
            geo.bones.push(bone);
        }
    }
    Ok(geo)
}

pub fn encode(geo: &Geometry, limit: usize) -> Result<Vec<u8>> {
    let (parents, parts, order) = hierarchy(&geo.bones)?;
    let mut w = Writer::new(limit);
    w.int(i32::from(geo.present))?;
    w.string(&geo.identifier)?;
    for x in geo.dimensions {
        w.float(x)?;
    }
    if let Some(offsets) = &geo.offsets {
        w.var(offsets.len() as i32)?;
        for x in offsets {
            w.float(*x)?;
        }
    } else {
        w.var(-1)?;
    }
    for x in geo.pads {
        w.var(x)?;
    }
    w.var(geo.bones.len() as i32)?;
    for b in &geo.bones {
        w.string(&b.name)?;
        w.string(&b.parent)?;
        for x in b.pivot {
            w.float(x)?;
        }
        for x in b.rotation {
            w.float(x)?;
        }
        for x in b.pads {
            w.var(x)?;
        }
        w.var(b.cubes.len() as i32)?;
        for c in &b.cubes {
            for x in c.pads {
                w.var(x)?;
            }
            w.var(c.faces.len() as i32)?;
            for f in &c.faces {
                for x in f {
                    w.float(*x)?;
                }
            }
        }
    }
    w.string(&geo.legacy)?;
    for i in 0..geo.bones.len() {
        w.int(parents[i])?;
        w.int(parts[i])?;
    }
    for index in order {
        w.int(index)?;
    }
    Ok(w.bytes)
}
