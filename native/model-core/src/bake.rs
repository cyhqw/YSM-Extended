use crate::Result;

fn negative(f: &[f32]) -> bool {
    let a = [f[8] - f[3], f[9] - f[4], f[10] - f[5]];
    for p in [13, 18] {
        let b = [f[p] - f[3], f[p + 1] - f[4], f[p + 2] - f[5]];
        let n = [
            a[1] * b[2] - a[2] * b[1],
            a[2] * b[0] - a[0] * b[2],
            a[0] * b[1] - a[1] * b[0],
        ];
        if n.iter().map(|x| x * x).sum::<f32>() > 1e-10 {
            return n[0] * f[0] + n[1] * f[1] + n[2] * f[2] < -1e-5;
        }
    }
    false
}
fn ulp(x: f32) -> f64 {
    let x = x.abs();
    if x == 0. {
        f32::from_bits(1) as f64
    } else {
        (f32::from_bits(x.to_bits() + 1) - x) as f64
    }
}
fn inverted(faces: &[f32]) -> bool {
    if faces.len() != 6 * 23 {
        return false;
    }
    let mut center = [0.; 3];
    let mut min = [f64::INFINITY; 3];
    let mut max = [f64::NEG_INFINITY; 3];
    let mut precision: f64 = 0.;
    for f in faces.as_chunks::<23>().0 {
        for p in 0..4 {
            for k in 0..3 {
                let x = f[3 + p * 5 + k];
                if !x.is_finite() {
                    return false;
                }
                center[k] += x as f64;
                min[k] = min[k].min(x as f64);
                max[k] = max[k].max(x as f64);
                precision = precision.max(ulp(x));
            }
        }
    }
    for x in &mut center {
        *x /= 24.;
    }
    let extent = (max[0] - min[0]).max(max[1] - min[1]).max(max[2] - min[2]);
    let tolerance = (extent * 1e-5).max(precision * 4.);
    let mut inward = 0;
    for (i, f) in faces.as_chunks::<23>().0.iter().enumerate() {
        let n = [f[0] as f64, f[1] as f64, f[2] as f64];
        let length = (n[0] * n[0] + n[1] * n[1] + n[2] * n[2]).sqrt();
        if !length.is_finite() || length == 0. {
            continue;
        }
        let mut mid = [0.; 3];
        for p in 0..4 {
            for k in 0..3 {
                mid[k] += f[3 + p * 5 + k] as f64;
            }
        }
        let distance = ((mid[0] / 4. - center[0]) * n[0]
            + (mid[1] / 4. - center[1]) * n[1]
            + (mid[2] / 4. - center[2]) * n[2])
            / length;
        if distance >= -tolerance {
            continue;
        }
        for j in 0..i {
            if inward & (1 << j) == 0 {
                continue;
            }
            let o = &faces[j * 23..j * 23 + 3];
            let ol = ((o[0] as f64).powi(2) + (o[1] as f64).powi(2) + (o[2] as f64).powi(2)).sqrt();
            let alignment =
                (n[0] * o[0] as f64 + n[1] * o[1] as f64 + n[2] * o[2] as f64) / (length * ol);
            if alignment < -0.999 {
                return true;
            }
        }
        inward |= 1 << i;
    }
    false
}

pub fn cull(
    bone_cubes: &[i32],
    cube_faces: &[i32],
    faces: &[f32],
    flags: &[u8],
    all_cutout: bool,
) -> Result<Vec<u8>> {
    if bone_cubes.iter().any(|n| *n < 0)
        || cube_faces.iter().any(|n| *n < 0)
        || bone_cubes.iter().map(|n| *n as usize).sum::<usize>() != cube_faces.len()
        || cube_faces.iter().map(|n| *n as usize).sum::<usize>() != flags.len()
        || faces.len() != flags.len() * 23
    {
        return Err("Invalid packed geometry lengths".into());
    }
    let mut culled = vec![0; cube_faces.len()];
    let mut cube = 0;
    let mut offset = 0;
    for &count in bone_cubes {
        let mut force = all_cutout;
        for _ in 0..count {
            let n = cube_faces[cube] as usize;
            let full = &faces[offset * 23..(offset + n) * 23];
            let mut visible = 0;
            let mut hole = false;
            let mut first = None;
            let mut planar = true;
            for (i, f) in full.as_chunks::<23>().0.iter().enumerate() {
                if flags[offset + i] & 1 == 0 {
                    continue;
                }
                visible += 1;
                hole |= flags[offset + i] & 2 != 0;
                if !force && negative(f) {
                    force = true;
                }
                let base = first.get_or_insert(f);
                for p in 0..4 {
                    let dot = (f[3 + p * 5] - base[3]) * base[0]
                        + (f[4 + p * 5] - base[4]) * base[1]
                        + (f[5 + p * 5] - base[5]) * base[2];
                    if dot.abs() > 1e-3 {
                        planar = false;
                    }
                }
            }
            culled[cube] = u8::from(
                visible != 0
                    && (force
                        || (!hole && visible >= 5)
                        || inverted(full)
                        || (!hole && visible > 1 && planar)),
            );
            cube += 1;
            offset += n;
        }
    }
    Ok(culled)
}
