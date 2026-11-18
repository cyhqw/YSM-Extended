use crate::{math::*, Result};

// All transport words are little endian. No unaligned casts or model handles.
pub const MAGIC: i32 = 0x59534d31;
const BONE_BYTES: usize = 32;
const QUAD_BYTES: usize = 96;
const VISIBLE: i32 = 1;
const ORTHONORMAL: i32 = 2;
pub fn int(b: &[u8], p: usize) -> i32 {
    i32::from_le_bytes(b[p..p + 4].try_into().unwrap())
}
pub fn float(b: &[u8], p: usize) -> f32 {
    f32::from_bits(int(b, p) as u32)
}
pub fn put_int(b: &mut [u8], p: usize, x: i32) {
    b[p..p + 4].copy_from_slice(&x.to_le_bytes());
}
pub fn put_float(b: &mut [u8], p: usize, x: f32) {
    put_int(b, p, x.to_bits() as i32);
}

pub fn prepare(
    geometry: &[u8],
    input: &[u8],
    out: &mut [u8],
    part: i32,
    light: i32,
    full_bright: i32,
) -> Result<usize> {
    if geometry.len() < 12 || int(geometry, 0) != MAGIC {
        return Err("Invalid mesh header".into());
    }
    let nb = usize::try_from(int(geometry, 4)).map_err(|_| "Invalid bone count")?;
    let nq = usize::try_from(int(geometry, 8)).map_err(|_| "Invalid quad count")?;
    let nv = nq.checked_mul(4).ok_or("Mesh too large")?;
    if geometry.len() != 12 + nb * (BONE_BYTES + 4) + nq * QUAD_BYTES
        || input.len() < 100 + nb * 64
        || out.len() < nb * 88 + nv * 36 + nq
    {
        return Err("Invalid mesh buffer lengths".into());
    }
    let root: Mat4 = std::array::from_fn(|i| float(input, i * 4));
    let root_normal: Mat3 = std::array::from_fn(|i| float(input, 64 + i * 4));
    let root_identity = is_identity(&root);
    let root_affine = is_affine(&root);
    let states = nb * 72;
    let vertices = nb * 88;
    let lights = vertices + nv * 32;
    let culling = lights + nv * 4;
    // Seed untouched locator slots from Java, including the fourth reserved slot.
    out[states..vertices].copy_from_slice(&input[100 + nb * 48..100 + nb * 64]);
    for index in 0..nb {
        let i = usize::try_from(int(geometry, 12 + nb * BONE_BYTES + index * 4))
            .map_err(|_| "Invalid calculation order")?;
        if i >= nb {
            return Err("Invalid bone index".into());
        }
        let b = 12 + i * BONE_BYTES;
        let parent = int(geometry, b);
        if parent < -1 || parent >= nb as i32 {
            return Err("Invalid parent index".into());
        }
        let p = 100 + i * 48;
        let mut mat: Mat4 = if parent == -1 {
            identity()
        } else {
            std::array::from_fn(|k| float(out, parent as usize * 72 + k * 4))
        };
        let ancestor_visible = parent == -1 || int(out, parent as usize * 72 + 68) != 0;
        let parent_orthonormal =
            parent == -1 || int(out, parent as usize * 72 + 64) & ORTHONORMAL != 0;
        let sx = float(input, p + 24);
        let sy = float(input, p + 28);
        let sz = float(input, p + 32);
        let collapsed = sx == 0. && sy == 0. && sz == 0.;
        let visible = ancestor_visible && float(input, p + 36) == 0. && !collapsed;
        let children = ancestor_visible && float(input, p + 40) == 0. && !collapsed;
        let pivot: [f32; 3] = std::array::from_fn(|k| float(geometry, b + 12 + k * 4));
        translate(
            &mut mat,
            (pivot[0] - float(input, p + 12)) * 0.0625,
            (pivot[1] + float(input, p + 16)) * 0.0625,
            (pivot[2] + float(input, p + 20)) * 0.0625,
        );
        rotate_joml(&mut mat, 2, float(input, p + 8));
        rotate_joml(&mut mat, 1, float(input, p + 4));
        rotate_joml(&mut mat, 0, float(input, p));
        if sx != 1. || sy != 1. || sz != 1. {
            scale(&mut mat, sx, sy, sz);
        }
        if visible && float(input, p + 44) != 0. {
            put_float(out, states + i * 16, -mat[12] * 16.);
            put_float(out, states + i * 16 + 4, mat[13] * 16.);
            put_float(out, states + i * 16 + 8, mat[14] * 16.);
        }
        translate(&mut mat, -pivot[0] / 16., -pivot[1] / 16., -pivot[2] / 16.);
        for (k, x) in mat.iter().enumerate() {
            put_float(out, i * 72 + k * 4, *x);
        }
        // JOML retains orthonormality through rotations and unit signed scales.
        let orthonormal = parent_orthonormal && sx.abs() == 1. && sy.abs() == 1. && sz.abs() == 1.;
        put_int(
            out,
            i * 72 + 64,
            i32::from(visible) | if orthonormal { ORTHONORMAL } else { 0 },
        );
        put_int(out, i * 72 + 68, i32::from(children));
    }
    let mut count = 0;
    let quads_start = 12 + nb * (BONE_BYTES + 4);
    let mut next_quad = 0;
    for i in 0..nb {
        let b = 12 + i * BONE_BYTES;
        let first =
            usize::try_from(int(geometry, b + 24)).map_err(|_| "Invalid bone quad range")?;
        let quads =
            usize::try_from(int(geometry, b + 28)).map_err(|_| "Invalid bone quad range")?;
        if first != next_quad || quads > nq - next_quad {
            return Err("Invalid bone quad range".into());
        }
        next_quad += quads;
        let flags = int(out, i * 72 + 64);
        let mask = int(geometry, b + 4);
        if quads == 0 || flags & VISIBLE == 0 || (part != 0 && mask != part && mask != 3) {
            continue;
        }
        let mat: Mat4 = std::array::from_fn(|k| float(out, i * 72 + k * 4));
        let global = if root_identity {
            mat
        } else if root_affine && is_affine(&mat) {
            mul_affine(&root, &mat)
        } else {
            mul(&root, &mat)
        };
        let local_normal = if flags & ORTHONORMAL != 0 {
            normal_orthonormal(&mat)
        } else {
            normal(&mat)
        };
        let norm = mul3(&root_normal, &local_normal);
        let packed = if int(geometry, b + 8) != 0 {
            full_bright
        } else {
            light
        };
        let first_byte = quads_start + first * QUAD_BYTES;
        let end_byte = first_byte + quads * QUAD_BYTES;
        for quad in geometry[first_byte..end_byte].as_chunks::<QUAD_BYTES>().0 {
            let n = direction(&norm, std::array::from_fn(|k| float(quad, 4 + k * 4)));
            out[culling + count / 4] = u8::from(int(quad, 0) != 0);
            for v in 0..4 {
                let source = &quad[16 + v * 20..36 + v * 20];
                let pos = point(
                    &global,
                    [float(source, 0), float(source, 4), float(source, 8)],
                );
                let dst = vertices + count * 32;
                let vertex = &mut out[dst..dst + 32];
                put_float(vertex, 0, pos[0]);
                put_float(vertex, 4, pos[1]);
                put_float(vertex, 8, pos[2]);
                put_float(vertex, 12, float(source, 12));
                put_float(vertex, 16, float(source, 16));
                put_float(vertex, 20, n[0]);
                put_float(vertex, 24, n[1]);
                put_float(vertex, 28, n[2]);
                put_int(out, lights + count * 4, packed);
                count += 1;
            }
        }
    }
    if next_quad != nq {
        return Err("Invalid bone quad range".into());
    }
    Ok(count)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn fixture() -> (Vec<u8>, Vec<u8>, Vec<u8>) {
        let bones = 3;
        let counts = [1, 10, 1];
        let quads: usize = counts.iter().sum();
        let mut geometry = vec![0; 12 + bones * (BONE_BYTES + 4) + quads * QUAD_BYTES];
        put_int(&mut geometry, 0, MAGIC);
        put_int(&mut geometry, 4, bones as i32);
        put_int(&mut geometry, 8, quads as i32);
        let mut first = 0;
        for (i, count) in counts.into_iter().enumerate() {
            let bone = 12 + i * BONE_BYTES;
            put_int(&mut geometry, bone, -1);
            put_int(&mut geometry, bone + 4, i as i32 + 1);
            put_int(&mut geometry, bone + 8, i32::from(i == 2));
            put_int(&mut geometry, bone + 24, first as i32);
            put_int(&mut geometry, bone + 28, count as i32);
            put_int(&mut geometry, 12 + bones * BONE_BYTES + i * 4, i as i32);
            for q in first..first + count {
                let quad = 12 + bones * (BONE_BYTES + 4) + q * QUAD_BYTES;
                put_int(&mut geometry, quad, i32::from(i != 1));
                put_float(&mut geometry, quad + 12, 1.);
                for v in 0..4 {
                    put_float(&mut geometry, quad + 16 + v * 20, i as f32 * 10.);
                }
            }
            first += count;
        }
        let mut input = vec![0; 100 + bones * 64];
        for (i, value) in identity().into_iter().enumerate() {
            put_float(&mut input, i * 4, value);
        }
        for (i, value) in [1., 0., 0., 0., 1., 0., 0., 0., 1.].into_iter().enumerate() {
            put_float(&mut input, 64 + i * 4, value);
        }
        for i in 0..bones {
            put_float(&mut input, 100 + i * 48 + 12, i as f32 + 2.);
            for k in 0..3 {
                put_float(&mut input, 100 + i * 48 + 24 + k * 4, 1.);
            }
            put_float(&mut input, 100 + i * 48 + 44, 1.);
            for k in 0..4 {
                put_float(&mut input, 100 + bones * 48 + i * 16 + k * 4, 99.);
            }
        }
        let output = vec![0; bones * 88 + quads * 4 * 36 + quads];
        (geometry, input, output)
    }

    #[test]
    fn bone_ranges_keep_background_light_culling_and_locator_slots() {
        let (geometry, input, mut output) = fixture();
        assert_eq!(
            prepare(&geometry, &input, &mut output, 1, 123, 999).unwrap(),
            8
        );
        let vertices = 3 * 88;
        let lights = vertices + 48 * 32;
        let culling = lights + 48 * 4;
        assert_eq!(float(&output, vertices), -2. / 16.);
        assert_eq!(float(&output, vertices + 4 * 32), 20. - 4. / 16.);
        assert_eq!(int(&output, lights), 123);
        assert_eq!(int(&output, lights + 4 * 4), 999);
        assert_eq!(&output[culling..culling + 2], &[1, 1]);
        for i in 0..3 {
            assert_eq!(float(&output, 3 * 72 + i * 16), i as f32 + 2.);
            assert_eq!(float(&output, 3 * 72 + i * 16 + 12), 99.);
        }
    }

    #[test]
    fn hidden_bone_ranges_do_not_modify_untouched_locators() {
        let (geometry, mut input, mut output) = fixture();
        put_float(&mut input, 100 + 48 + 36, 1.);
        assert_eq!(
            prepare(&geometry, &input, &mut output, 0, 123, 999).unwrap(),
            8
        );
        assert_eq!(float(&output, 3 * 72 + 16), 99.);
    }

    #[test]
    fn malformed_quad_ranges_fail_without_reading_past_buffers() {
        let (mut geometry, input, mut output) = fixture();
        put_int(&mut geometry, 12 + BONE_BYTES + 24, 999);
        assert_eq!(
            prepare(&geometry, &input, &mut output, 1, 123, 999).unwrap_err(),
            "Invalid bone quad range"
        );
    }
}
