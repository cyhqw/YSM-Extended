//! The compression kind is supplied by the Java container/crypto layer.
use crate::Result;
use std::borrow::Cow;
use std::io::{Cursor, Read};

pub const RAW: i32 = 0;
pub const STANDARD_ZSTD: i32 = 1;
pub const YSM_ZSTD: i32 = 2;
const MAX_WINDOW: u64 = 1 << 23;

/// A private cache uses a standard single Zstd frame with a checksum and pledged raw length.
pub fn encode_standard(input: &[u8], level: i32, limit: usize) -> Result<Vec<u8>> {
    use zstd::zstd_safe::{self, CCtx, CParameter};
    let mut encoder = CCtx::create();
    for parameter in [
        CParameter::CompressionLevel(level),
        CParameter::ChecksumFlag(true),
        CParameter::ContentSizeFlag(true),
        CParameter::WindowLog(23),
    ] {
        encoder
            .set_parameter(parameter)
            .map_err(|code| zstd_safe::get_error_name(code).to_string())?;
    }
    let capacity = zstd_safe::compress_bound(input.len()).min(limit);
    let mut output = Vec::with_capacity(capacity);
    // One-shot compression borrows the already serialized body instead of buffering another input copy.
    encoder.compress2(&mut output, input).map_err(|code| {
        let error = zstd_safe::get_error_name(code);
        if error == "Destination buffer is too small" {
            "Native model output exceeds loading budget".into()
        } else {
            format!("Failed to compress private cache: {error}")
        }
    })?;
    Ok(output)
}

/// Header-only size query lets Java reserve the shared budget before decompression begins.
pub fn declared_size(input: &[u8], kind: i32) -> Result<i64> {
    if kind == RAW {
        return Ok(input.len() as i64);
    }
    if kind != STANDARD_ZSTD && kind != YSM_ZSTD {
        return Err("Unknown model compression kind".into());
    }
    available(input, 0, 5)?;
    if input[..4] != [0x28, 0xb5, 0x2f, 0xfd] {
        return Err("Invalid Zstd magic".into());
    }
    let descriptor = input[4];
    if descriptor & 0x1b != 0 {
        return Err("Unsupported Zstd frame descriptor or dictionary".into());
    }
    let single = descriptor & 0x20 != 0;
    let at = 5 + usize::from(!single);
    let size_bytes = match descriptor >> 6 {
        0 => usize::from(single),
        n => 1 << n,
    };
    available(input, at, size_bytes)?;
    if size_bytes == 0 {
        return Ok(-1);
    }
    let mut size = 0u64;
    for i in 0..size_bytes {
        size |= (input[at + i] as u64) << (i * 8);
    }
    if size_bytes == 2 {
        size += 256;
    }
    i64::try_from(size).map_err(|_| "Unsigned Zstd content length exceeds supported range".into())
}

fn available(bytes: &[u8], at: usize, size: usize) -> Result<()> {
    if at > bytes.len() || size > bytes.len() - at {
        return Err("Truncated Zstd frame".into());
    }
    Ok(())
}

fn restore(bytes: &mut [u8]) -> Result<()> {
    available(bytes, 0, 5)?;
    if bytes[..4] != [0x28, 0xb5, 0x2f, 0xfd] {
        return Err("Invalid YSM Zstd magic".into());
    }
    let descriptor = bytes[4];
    bytes[4] &= !4; // The wire compressor sets this bit but omits the checksum.
    let single = descriptor & 0x20 != 0;
    let dictionary = match descriptor & 3 {
        0 => 0,
        1 => 1,
        2 => 2,
        _ => 4,
    };
    let size = match descriptor >> 6 {
        0 => usize::from(single),
        n => 1 << n,
    };
    let mut at = 5 + usize::from(!single) + dictionary + size;
    loop {
        available(bytes, at, 3)?;
        let b0 = bytes[at];
        let last = (b0 >> 7) & 1;
        let kind = match (b0 >> 5) & 3 {
            0 => 2,
            1 => 1,
            2 => 3,
            _ => 0,
        };
        let size = ((((b0 & 31) as usize) << 16)
            | bytes[at + 1] as usize
            | ((bytes[at + 2] as usize) << 8))
            ^ 0xd4e9;
        let header = last as u32 | (kind << 1) | ((size as u32) << 3);
        bytes[at..at + 3].copy_from_slice(&header.to_le_bytes()[..3]);
        let stored = if kind == 1 { 1 } else { size };
        available(bytes, at + 3, stored)?;
        at += 3 + stored;
        if last != 0 {
            break;
        }
    }
    Ok(())
}

/// Mirrors the Java frame boundary validation before delegating block decoding to libzstd.
fn inspect(bytes: &[u8], require_checksum: bool, limit: usize) -> Result<Option<usize>> {
    available(bytes, 0, 5)?;
    if bytes[..4] != [0x28, 0xb5, 0x2f, 0xfd] {
        return Err("Invalid Zstd magic".into());
    }
    let descriptor = bytes[4];
    if descriptor & 0x1b != 0 {
        return Err("Unsupported Zstd frame descriptor or dictionary".into());
    }
    let checksum = descriptor & 4 != 0;
    if require_checksum && !checksum {
        return Err("Cache frame checksum is missing".into());
    }
    let single = descriptor & 0x20 != 0;
    let mut at = 5;
    if !single {
        available(bytes, at, 1)?;
        let wd = bytes[at];
        at += 1;
        let base = 1u64 << (10 + (wd >> 3));
        if base + (base / 8) * (wd & 7) as u64 > MAX_WINDOW {
            return Err("Zstd window is too large".into());
        }
    }
    let size_bytes = match descriptor >> 6 {
        0 => usize::from(single),
        n => 1 << n,
    };
    available(bytes, at, size_bytes)?;
    let content = if size_bytes != 0 {
        let mut size = 0u64;
        for i in 0..size_bytes {
            size |= (bytes[at + i] as u64) << (i * 8);
        }
        if size_bytes == 2 {
            size += 256;
        }
        if size > limit as u64 {
            return Err("Decompressed model exceeds the configured memory limit".into());
        }
        Some(size as usize)
    } else {
        None
    };
    at += size_bytes;
    let mut minimum = 0usize;
    loop {
        available(bytes, at, 3)?;
        let header = u32::from_le_bytes([bytes[at], bytes[at + 1], bytes[at + 2], 0]);
        at += 3;
        let kind = (header >> 1) & 3;
        let size = (header >> 3) as usize;
        if kind == 3 || size > 128 * 1024 {
            return Err("Invalid Zstd block".into());
        }
        let stored = if kind == 1 { 1 } else { size };
        available(bytes, at, stored)?;
        at += stored;
        if kind != 2 {
            minimum = minimum.checked_add(size).ok_or("Zstd size overflow")?;
            if minimum > limit || content.is_some_and(|n| minimum > n) {
                return Err("Zstd blocks exceed declared content size".into());
            }
        }
        if header & 1 != 0 {
            break;
        }
    }
    if checksum {
        available(bytes, at, 4)?;
        at += 4;
    }
    if at != bytes.len() {
        return Err("Trailing bytes or concatenated Zstd frames are not supported".into());
    }
    Ok(content)
}

pub fn decode(input: &[u8], kind: i32, expected: i64, limit: usize) -> Result<Cow<'_, [u8]>> {
    if expected < -1 {
        return Err("Invalid expected decompressed size".into());
    }
    if kind == RAW {
        if input.len() > limit || (expected >= 0 && expected as u64 != input.len() as u64) {
            return Err("Invalid raw model length".into());
        }
        return Ok(Cow::Borrowed(input));
    }
    let mut frame = match kind {
        STANDARD_ZSTD => Cow::Borrowed(input),
        YSM_ZSTD => Cow::Owned(input.to_vec()),
        _ => return Err("Unknown model compression kind".into()),
    };
    if kind == YSM_ZSTD {
        restore(frame.to_mut())?;
    }
    let declared = inspect(&frame, kind == STANDARD_ZSTD, limit)?;
    if expected > limit as i64 {
        return Err("Decompressed model exceeds the configured memory limit".into());
    }
    if expected >= 0 && declared.is_some_and(|n| n as i64 != expected) {
        return Err("Frame content size disagrees with cache payload length".into());
    }
    let expected = if expected >= 0 {
        Some(expected as usize)
    } else {
        declared
    };
    let mut decoder = zstd::stream::read::Decoder::new(Cursor::new(frame.as_ref()))
        .map_err(|e| e.to_string())?
        .single_frame();
    decoder.window_log_max(23).map_err(|e| e.to_string())?;
    let mut out = Vec::with_capacity(expected.unwrap_or(64 * 1024).min(limit));
    let mut block = [0u8; 16 * 1024];
    loop {
        let n = decoder
            .read(&mut block)
            .map_err(|e| format!("Invalid Zstd body: {e}"))?;
        if n == 0 {
            break;
        }
        if n > limit - out.len() || expected.is_some_and(|size| n > size.saturating_sub(out.len()))
        {
            return Err("Frame produced more bytes than declared".into());
        }
        out.extend_from_slice(&block[..n]);
    }
    if expected.is_some_and(|n| n != out.len()) {
        return Err("Frame produced fewer bytes than declared".into());
    }
    Ok(Cow::Owned(out))
}
