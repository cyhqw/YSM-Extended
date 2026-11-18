pub type Mat4 = [f32; 16];
pub type Mat3 = [f32; 9];

pub fn identity() -> Mat4 {
    [
        1., 0., 0., 0., 0., 1., 0., 0., 0., 0., 1., 0., 0., 0., 0., 1.,
    ]
}

pub fn mul(a: &Mat4, b: &Mat4) -> Mat4 {
    let mut out = [0.; 16];
    for c in 0..4 {
        for r in 0..4 {
            out[c * 4 + r] = a[r] * b[c * 4]
                + a[4 + r] * b[c * 4 + 1]
                + a[8 + r] * b[c * 4 + 2]
                + a[12 + r] * b[c * 4 + 3];
        }
    }
    out
}

pub fn is_identity(a: &Mat4) -> bool {
    *a == identity()
}

pub fn is_affine(a: &Mat4) -> bool {
    a[3] == 0. && a[7] == 0. && a[11] == 0. && a[15] == 1.
}

/// Both inputs have an affine last row. Keep JOML's multiplication order.
pub fn mul_affine(a: &Mat4, b: &Mat4) -> Mat4 {
    let mut out = [0.; 16];
    for c in 0..3 {
        for r in 0..3 {
            out[c * 4 + r] = a[r] * b[c * 4] + a[4 + r] * b[c * 4 + 1] + a[8 + r] * b[c * 4 + 2];
        }
    }
    for r in 0..3 {
        out[12 + r] = a[r] * b[12] + a[4 + r] * b[13] + a[8 + r] * b[14] + a[12 + r];
    }
    out[15] = 1.;
    out
}

// Keep JOML's addition order; += would add the previous translation first.
#[allow(clippy::assign_op_pattern)]
pub fn translate(a: &mut Mat4, x: f32, y: f32, z: f32) {
    for r in 0..4 {
        a[12 + r] = a[r] * x + a[4 + r] * y + a[8 + r] * z + a[12 + r];
    }
}

pub fn rotate(a: &mut Mat4, axis: usize, angle: f32) {
    // Geometry import retains its established double-trig rounding.
    let s = (angle as f64).sin() as f32;
    let c = (angle as f64).cos() as f32;
    rotate_coefficients(a, axis, s, c);
}

/// Runtime bone transforms follow JOML's default float cosFromSin path.
pub fn rotate_joml(a: &mut Mat4, axis: usize, angle: f32) {
    // Multiplication by zero must still propagate non-finite parent values.
    if angle == 0. && a.iter().all(|value| value.is_finite()) {
        return;
    }
    let s = (angle as f64).sin() as f32;
    let c = cos_from_sin(s, angle);
    rotate_coefficients(a, axis, s, c);
}

fn cos_from_sin(s: f32, angle: f32) -> f32 {
    let c = ((1. - s * s) as f64).sqrt() as f32;
    let a = angle + std::f32::consts::FRAC_PI_2;
    // Float-to-int narrowing deliberately matches Java, including large angles.
    let mut b = a - ((a / std::f32::consts::TAU) as i32 as f32) * std::f32::consts::TAU;
    if b < 0. {
        b += std::f32::consts::TAU;
    }
    if b >= std::f32::consts::PI {
        -c
    } else {
        c
    }
}

fn rotate_coefficients(a: &mut Mat4, axis: usize, s: f32, c: f32) {
    let (i, j) = match axis {
        0 => (1, 2),
        1 => (2, 0),
        _ => (0, 1),
    };
    for r in 0..4 {
        let x = a[i * 4 + r];
        let y = a[j * 4 + r];
        a[i * 4 + r] = x * c + y * s;
        a[j * 4 + r] = x * -s + y * c;
    }
}

pub fn scale(a: &mut Mat4, x: f32, y: f32, z: f32) {
    for r in 0..4 {
        a[r] *= x;
        a[4 + r] *= y;
        a[8 + r] *= z;
    }
}

pub fn point(a: &Mat4, p: [f32; 3]) -> [f32; 3] {
    std::array::from_fn(|r| a[r] * p[0] + a[4 + r] * p[1] + a[8 + r] * p[2] + a[12 + r])
}

pub fn normal(a: &Mat4) -> Mat3 {
    let m00m11 = a[0] * a[5];
    let m01m10 = a[1] * a[4];
    let m02m10 = a[2] * a[4];
    let m00m12 = a[0] * a[6];
    let m01m12 = a[1] * a[6];
    let m02m11 = a[2] * a[5];
    let inv =
        1. / ((m00m11 - m01m10) * a[10] + (m02m10 - m00m12) * a[9] + (m01m12 - m02m11) * a[8]);
    [
        (a[5] * a[10] - a[9] * a[6]) * inv,
        (a[8] * a[6] - a[4] * a[10]) * inv,
        (a[4] * a[9] - a[8] * a[5]) * inv,
        (a[9] * a[2] - a[1] * a[10]) * inv,
        (a[0] * a[10] - a[8] * a[2]) * inv,
        (a[8] * a[1] - a[0] * a[9]) * inv,
        (m01m12 - m02m11) * inv,
        (m02m10 - m00m12) * inv,
        (m00m11 - m01m10) * inv,
    ]
}

pub fn normal_orthonormal(a: &Mat4) -> Mat3 {
    [a[0], a[1], a[2], a[4], a[5], a[6], a[8], a[9], a[10]]
}

pub fn mul3(a: &Mat3, b: &Mat3) -> Mat3 {
    std::array::from_fn(|i| {
        let r = i % 3;
        let c = i / 3;
        a[r] * b[c * 3] + a[3 + r] * b[c * 3 + 1] + a[6 + r] * b[c * 3 + 2]
    })
}

pub fn direction(a: &Mat3, p: [f32; 3]) -> [f32; 3] {
    let mut v: [f32; 3] = std::array::from_fn(|r| a[r] * p[0] + a[3 + r] * p[1] + a[6 + r] * p[2]);
    let inv = (1. / ((v[0] * v[0] + v[1] * v[1] + v[2] * v[2]) as f64).sqrt()) as f32;
    for x in &mut v {
        *x *= inv;
    }
    v
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn runtime_trig_matches_joml_float_reference_bits() {
        // Captured from JOML 1.10.8 Math.sin/cosFromSin with FASTMATH=false.
        let cases = [
            (0x3cf5c28f, 0x3cf5b91f, 0x3f7fe283),
            (0x3d75c28f, 0x3d759cd1, 0x3f7f8a12),
            (0x3fc90fdb, 0x3f800000, 0x80000000),
            (0xbfc90fdb, 0xbf800000, 0x00000000),
            (0x40490fdb, 0xb3bbbd2e, 0xbf800000),
            (0xc0490fdb, 0x33bbbd2e, 0xbf800000),
            (0x4096cbe4, 0xbf800000, 0x00000000),
            (0x40c90fdb, 0x343bbd2e, 0x3f800000),
            (0xc0c90fdb, 0xb43bbd2e, 0x3f800000),
            (0x4196cbe4, 0x334cde2e, 0x3f800000),
            (0x501502f9, 0xbef99a64, 0x3f5f84c4),
            (0xd01502f9, 0x3ef99a64, 0x3f5f84c4),
        ];
        for (angle, sin, cos) in cases {
            let angle = f32::from_bits(angle);
            let actual_sin = (angle as f64).sin() as f32;
            assert_eq!(actual_sin.to_bits(), sin, "sin({angle})");
            assert_eq!(
                cos_from_sin(actual_sin, angle).to_bits(),
                cos,
                "cos({angle})"
            );
        }
    }

    #[test]
    fn zero_rotation_retains_non_finite_multiplication_semantics() {
        let mut mat = identity();
        mat[4] = f32::INFINITY;
        rotate_joml(&mut mat, 2, 0.);
        assert!(mat[0].is_nan(), "infinity times zero must propagate");
        let mut finite = identity();
        translate(&mut finite, 1., 2., 3.);
        let expected = finite;
        rotate_joml(&mut finite, 2, 0.);
        assert_eq!(finite, expected);
    }

    #[test]
    fn affine_multiplication_keeps_translations_and_signed_scales() {
        let mut root = identity();
        translate(&mut root, 0.4, -0.3, 0.2);
        rotate_joml(&mut root, 1, 0.3);
        scale(&mut root, 0.7, -1.2, 0.9);
        let mut local = identity();
        translate(&mut local, -0.2, 0.8, 0.6);
        rotate_joml(&mut local, 2, -0.4);
        assert!(is_affine(&root) && is_affine(&local));
        assert_eq!(mul_affine(&root, &local), mul(&root, &local));
        root[3] = 0.1;
        assert!(!is_affine(&root));
        root[3] = 0.;
        root[0] = f32::NAN;
        assert!(!is_identity(&root));
    }

    #[test]
    fn orthonormal_normal_matrix_includes_reflections() {
        let mut mat = identity();
        rotate_joml(&mut mat, 2, 0.03);
        rotate_joml(&mut mat, 1, 0.06);
        rotate_joml(&mut mat, 0, -0.09);
        scale(&mut mat, -1., 1., -1.);
        for (expected, actual) in normal(&mat).into_iter().zip(normal_orthonormal(&mat)) {
            assert!((expected - actual).abs() < 0.00001);
        }
    }
}
