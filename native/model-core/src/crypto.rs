//! YSM crypto-3 envelope. Reproduces the project variants of CityHash, XChaCha20 and MT19937-64.
//! Do not substitute standard implementations: the constants and state updates are part of the wire format.
use crate::Result;
use std::num::Wrapping as W;
type U = W<u64>;
const K0: U = W(0xe4986a230e5aaa17);
const K1: U = W(0x91af10802cab25a5);
const K2: U = W(0xaf29ce778879d9c7);
const KM: U = W(0xde0f6ee09bdbab91);
fn f64(s: &[u8], p: usize) -> U {
    W(u64::from_le_bytes(s[p..p + 8].try_into().unwrap()))
}
fn f32(s: &[u8], p: usize) -> U {
    W(u32::from_le_bytes(s[p..p + 4].try_into().unwrap()) as u64)
}
fn rot(x: U, n: u32) -> U {
    W(x.0.rotate_right(n))
}
fn mix(x: U) -> U {
    W(x.0 ^ (x.0 >> 47))
}
fn rev(x: U) -> U {
    W(x.0.swap_bytes())
}
fn h16(u: U, v: U) -> U {
    KM * mix((mix((u ^ v) * KM) ^ u) * KM)
}
fn h16m(u: U, v: U, m: U) -> U {
    let a = mix((u ^ v) * m);
    mix((v ^ a) * m) * m
}
fn weak(s: &[u8], p: usize, mut a: U, mut b: U) -> (U, U) {
    let w = f64(s, p);
    let x = f64(s, p + 8);
    let y = f64(s, p + 16);
    let z = f64(s, p + 24);
    a += w;
    b = rot(b + a + z, 21);
    let c = a;
    a += x;
    a += y;
    b += rot(a, 44);
    (a + z, b + c)
}
fn hash64(s: &[u8]) -> u64 {
    let len = s.len();
    let l = W(len as u64);
    let m = K2 + l * W(2);
    if len <= 16 {
        if len >= 8 {
            let a = f64(s, 0) + K2;
            let b = f64(s, len - 8);
            return h16m(rot(b, 37) * m + a, (rot(a, 25) + b) * m, m).0;
        }
        if len >= 4 {
            return h16m(l + (f32(s, 0) << 3), f32(s, len - 4), m).0;
        }
        if len > 0 {
            let y = W(s[0] as u64 + ((s[len / 2] as u64) << 8));
            let z = l + W((s[len - 1] as u64) << 2);
            return (mix(y * K2 ^ z * K0) * K2).0;
        }
        return K2.0;
    }
    if len <= 32 {
        let a = f64(s, 0) * K1;
        let b = f64(s, 8);
        let c = f64(s, len - 8) * m;
        let d = f64(s, len - 16) * K2;
        return h16m(rot(a + b, 43) + rot(c, 30) + d, a + rot(b + K2, 18) + c, m).0;
    }
    if len <= 64 {
        let mut a = f64(s, 0) * K2;
        let mut b = f64(s, 8);
        let c = f64(s, len - 24);
        let d = f64(s, len - 32);
        let e = f64(s, 16) * K2;
        let f = f64(s, 24) * W(9);
        let g = f64(s, len - 8);
        let h = f64(s, len - 16) * m;
        let u = rot(a + g, 43) + (rot(b, 30) + c) * W(9);
        let v = ((a + g) ^ d) + f + W(1);
        let w = rev((u + v) * m) + h;
        let x = rot(e + f, 42) + c;
        let y = (rev((v + w) * m) + g) * m;
        let z = e + f + c;
        a = rev((x + z) * m + y) + b;
        b = mix((z + a) * m + d + h) * m;
        return (b + x).0;
    }
    let mut x = f64(s, len - 40);
    let mut y = f64(s, len - 16) + f64(s, len - 56);
    let mut z = h16(f64(s, len - 48) + l, f64(s, len - 24));
    let mut v = weak(s, len - 64, l, z);
    let mut w = weak(s, len - 32, y + K1, x);
    x = x * K1 + f64(s, 0);
    let mut remaining = (len - 1) & !63;
    let mut p = 0;
    loop {
        x = rot(x + y + v.0 + f64(s, p + 8), 37) * K1;
        y = rot(y + v.1 + f64(s, p + 48), 42) * K1;
        x ^= w.1;
        y += v.0 + f64(s, p + 40);
        z = rot(z + w.0, 33) * K1;
        v = weak(s, p, v.1 * K1, x + w.0);
        w = weak(s, p + 32, z + w.1, y + f64(s, p + 16));
        std::mem::swap(&mut z, &mut x);
        p += 64;
        remaining -= 64;
        if remaining == 0 {
            break;
        }
    }
    h16(h16(v.0, w.0) + mix(y) * K1 + z, h16(v.1, w.1) + x).0
}
fn seeded(s: &[u8], seed: u64) -> u64 {
    h16(W(hash64(s)) - K2, W(seed)).0
}

struct Mt {
    state: [u64; 312],
    index: usize,
}
impl Mt {
    fn new(seed: u64) -> Self {
        let mut state = [0; 312];
        state[0] = seed;
        for i in 1..312 {
            state[i] = 6364136223846793005u64
                .wrapping_mul(state[i - 1] ^ (state[i - 1] >> 62))
                .wrapping_add(i as u64);
        }
        Self { state, index: 312 }
    }
    fn next(&mut self) -> u64 {
        if self.index >= 312 {
            for i in 0..312 {
                let x =
                    (self.state[i] & 0xffffffff80000000) | (self.state[(i + 1) % 312] & 0x7fffffff);
                let mut a = x >> 1;
                if x & 1 != 0 {
                    a ^= 0xb5026f5aa96619e9;
                }
                self.state[i] = self.state[(i + 156) % 312] ^ a;
            }
            self.index = 0;
        }
        let mut y = self.state[self.index];
        self.index += 1;
        y ^= (y >> 29) & 0x5555555555555555;
        y ^= (y << 17) & 0x71d67fffeda60000;
        y ^= (y << 37) & 0xfff7eee000000000;
        y ^= y >> 43;
        y
    }
}
fn quarter(x: &mut [u32; 16], a: usize, b: usize, c: usize, d: usize) {
    x[a] = x[a].wrapping_add(x[b]);
    x[d] = (x[d] ^ x[a]).rotate_left(16);
    x[c] = x[c].wrapping_add(x[d]);
    x[b] = (x[b] ^ x[c]).rotate_left(12);
    x[a] = x[a].wrapping_add(x[b]);
    x[d] = (x[d] ^ x[a]).rotate_left(8);
    x[c] = x[c].wrapping_add(x[d]);
    x[b] = (x[b] ^ x[c]).rotate_left(7);
}
fn shuffle(x: &mut [u32; 16], rounds: u32) {
    for _ in 0..rounds / 2 {
        quarter(x, 0, 4, 8, 12);
        quarter(x, 1, 5, 9, 13);
        quarter(x, 2, 6, 10, 14);
        quarter(x, 3, 7, 11, 15);
        quarter(x, 0, 5, 10, 15);
        quarter(x, 1, 6, 11, 12);
        quarter(x, 2, 7, 8, 13);
        quarter(x, 3, 4, 9, 14);
    }
}
fn words(s: &[u8]) -> Vec<u32> {
    s.chunks_exact(4)
        .map(|x| u32::from_le_bytes(x.try_into().unwrap()))
        .collect()
}
fn chacha(s: &[u8], key: &[u8], nonce: &[u8], seed: u64) -> Vec<u8> {
    let k = words(key);
    let n = words(nonce);
    let sigma = [0x61707865, 0x3320646e, 0x79622d32, 0x6b206574];
    let mut keyiv = [0; 56];
    keyiv[..32].copy_from_slice(key);
    keyiv[32..].copy_from_slice(nonce);
    let h = seeded(&keyiv, seed);
    let mut rounds = 10 * ((h % 3) as u32) + 10;
    let mut sub = [0; 16];
    sub[..4].copy_from_slice(&sigma);
    sub[4..12].copy_from_slice(&k);
    sub[12..].copy_from_slice(&n[..4]);
    shuffle(&mut sub, rounds);
    let mut state = [0; 16];
    state[..4].copy_from_slice(&sigma);
    state[4..8].copy_from_slice(&sub[..4]);
    state[8..12].copy_from_slice(&sub[12..]);
    state[14] = n[4];
    state[15] = n[5];
    let mut chunk = (((h & 63) | 64) << 6) as usize;
    let mut out = vec![0; s.len()];
    let mut p = 0;
    while p < s.len() {
        chunk = chunk.min(s.len() - p);
        let end = p + chunk;
        for at in (p..end).step_by(64) {
            let mut block = state;
            shuffle(&mut block, rounds);
            for i in 0..16 {
                block[i] = block[i].wrapping_add(state[i]);
            }
            let count = (end - at).min(64);
            for j in 0..count {
                out[at + j] = s[at + j] ^ ((block[j / 4] >> ((j % 4) * 8)) as u8);
            }
            state[12] = state[12].wrapping_add(1);
            if state[12] == 0 {
                state[13] = state[13].wrapping_add(1);
            }
        }
        if end < s.len() {
            let h = seeded(&out[p..end], seed);
            rounds = 10 * ((h % 3) as u32) + 10;
            for (i, value) in state.iter_mut().enumerate().skip(4) {
                *value ^= if i % 2 == 0 {
                    h as u32
                } else {
                    (h >> 32) as u32
                };
            }
            chunk = (((h & 63) | 64) << 6) as usize;
        }
        p = end;
    }
    out
}
fn mt_xor(data: &mut [u8], keyiv: &[u8]) {
    let mut mt = Mt::new(seeded(keyiv, 0xd017cbba7b5d3581));
    for chunk in data.chunks_mut(8) {
        let key = mt.next().to_le_bytes();
        for (x, k) in chunk.iter_mut().zip(key) {
            *x ^= k;
        }
    }
}
pub struct DecryptedFrame {
    bytes: Vec<u8>,
    offset: usize,
}

impl DecryptedFrame {
    pub fn as_slice(&self) -> &[u8] {
        &self.bytes[self.offset..]
    }
}

pub fn decrypt(file: &[u8]) -> Result<DecryptedFrame> {
    if file.len() < 72 {
        return Err("Invalid YSM file: File too short.".into());
    }
    let header = file.iter().position(|x| *x == 0).unwrap_or(file.len());
    let tail = file.len() - 64;
    if tail < 5 || header > tail - 5 {
        return Err("Invalid YSM file header length".into());
    }
    let expected = f64(file, tail + 56).0;
    {
        if seeded(&file[..file.len() - 8], 0x9e5599db80c67c29) != expected {
            return Err("Corrupted YSM file: File hash mismatch.".into());
        }
    }
    if u32::from_le_bytes(file[header + 1..header + 5].try_into().unwrap()) != 3 {
        return Err("Invalid YSM file: Crypto version is not 3.".into());
    }
    let key = &file[tail..tail + 32];
    let iv = &file[tail + 32..tail + 56];
    let mut clear = { chacha(&file[header + 5..tail], key, iv, 0xa62b1a2c43842bc3) };
    {
        mt_xor(&mut clear, &file[tail..tail + 56]);
    }
    if clear.len() < 2 {
        return Err("Invalid YSM payload length".into());
    }
    let offset = 2 + (((clear[0] as usize) | ((clear[1] as usize) << 8)) & 0x3ff);
    if offset > clear.len() {
        return Err("Invalid YSM payload padding".into());
    }
    Ok(DecryptedFrame {
        bytes: clear,
        offset,
    })
}

#[cfg(test)]
mod tests;
