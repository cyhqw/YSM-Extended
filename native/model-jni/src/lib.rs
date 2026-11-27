use jni::{objects::JByteArray, sys::jbyteArray};
use jni::{
    objects::{JBooleanArray, JFloatArray, JIntArray, ReleaseMode},
    sys::jboolean,
};
use jni::{
    objects::{JByteBuffer, JClass},
    sys::jint,
    JNIEnv,
};
use std::panic::{catch_unwind, AssertUnwindSafe};
mod animation;
mod envelope;
mod resources;

#[no_mangle]
pub extern "system" fn Java_com_elfmcys_yesstevemodel_client_nativecpu_NativeModelBridge_modelBodySize(
    mut env: JNIEnv,
    _class: JClass,
    input: JByteArray,
    compression: jint,
) -> jni::sys::jlong {
    boundary(&mut env, |env| {
        let input = env.convert_byte_array(input).map_err(|e| e.to_string())?;
        ysm_model_core::compressed::declared_size(&input, compression)
    })
}

#[no_mangle]
pub extern "system" fn Java_com_elfmcys_yesstevemodel_client_nativecpu_NativeModelBridge_parseModelBody(
    mut env: JNIEnv,
    _class: JClass,
    input: JByteArray,
    compression: jint,
    format: jint,
    embedded_format: jboolean,
    footer_kind: jint,
    expected_length: jni::sys::jlong,
    decompressed_limit: jint,
    output_limit: jint,
    normalize_cache: jboolean,
) -> jbyteArray {
    boundary(&mut env, |env| {
        parse_model_body(
            env,
            input,
            compression,
            format,
            embedded_format,
            footer_kind,
            expected_length,
            decompressed_limit,
            output_limit,
            normalize_cache,
            ModelTransfer::Full,
        )
    })
}

#[no_mangle]
pub extern "system" fn Java_com_elfmcys_yesstevemodel_client_nativecpu_NativeModelBridge_parseModelBodyForRuntime(
    mut env: JNIEnv,
    _class: JClass,
    input: JByteArray,
    compression: jint,
    format: jint,
    embedded_format: jboolean,
    footer_kind: jint,
    expected_length: jni::sys::jlong,
    decompressed_limit: jint,
    output_limit: jint,
    normalize_cache: jboolean,
) -> jbyteArray {
    boundary(&mut env, |env| {
        parse_model_body(
            env,
            input,
            compression,
            format,
            embedded_format,
            footer_kind,
            expected_length,
            decompressed_limit,
            output_limit,
            normalize_cache,
            ModelTransfer::Runtime,
        )
    })
}

#[no_mangle]
pub extern "system" fn Java_com_elfmcys_yesstevemodel_client_nativecpu_NativeModelBridge_parseModelBodyForCache(
    mut env: JNIEnv,
    _class: JClass,
    input: JByteArray,
    compression: jint,
    format: jint,
    embedded_format: jboolean,
    footer_kind: jint,
    expected_length: jni::sys::jlong,
    decompressed_limit: jint,
    output_limit: jint,
    normalize_cache: jboolean,
) -> jbyteArray {
    boundary(&mut env, |env| {
        parse_model_body(
            env,
            input,
            compression,
            format,
            embedded_format,
            footer_kind,
            expected_length,
            decompressed_limit,
            output_limit,
            normalize_cache,
            ModelTransfer::Cache,
        )
    })
}

#[derive(Clone, Copy)]
enum ModelTransfer {
    Full,
    Runtime,
    Cache,
}

#[allow(clippy::too_many_arguments)]
fn parse_model_body(
    env: &mut JNIEnv,
    input: JByteArray,
    compression: jint,
    format: jint,
    embedded_format: jboolean,
    footer_kind: jint,
    expected_length: jni::sys::jlong,
    decompressed_limit: jint,
    output_limit: jint,
    normalize_cache: jboolean,
    transfer: ModelTransfer,
) -> Result<jbyteArray, String> {
    let limit = usize::try_from(decompressed_limit).map_err(|_| "Invalid decompression limit")?;
    let output_limit = usize::try_from(output_limit).map_err(|_| "Invalid output limit")?;
    let input = env.convert_byte_array(input).map_err(|e| e.to_string())?;
    let body = ysm_model_core::compressed::decode(&input, compression, expected_length, limit)?;
    let model = if matches!(transfer, ModelTransfer::Runtime) {
        ysm_model_core::binary::parse_for_runtime(
            &body,
            format,
            embedded_format != 0,
            footer_kind,
            normalize_cache != 0,
            output_limit,
        )?
    } else {
        ysm_model_core::binary::parse(
            &body,
            format,
            embedded_format != 0,
            footer_kind,
            normalize_cache != 0,
            output_limit,
        )?
    };
    let output = match transfer {
        ModelTransfer::Full => model.encode(output_limit)?,
        ModelTransfer::Runtime => model.encode_runtime_compact(output_limit)?,
        ModelTransfer::Cache => model.encode_for_cache(output_limit)?,
    };
    Ok(env
        .byte_array_from_slice(&output)
        .map_err(|e| e.to_string())?
        .into_raw())
}

#[no_mangle]
pub extern "system" fn Java_com_elfmcys_yesstevemodel_client_nativecpu_NativeModelBridge_compressModelBody(
    mut env: JNIEnv,
    _class: JClass,
    input: JByteArray,
    offset: jint,
    length: jint,
    level: jint,
    output_limit: jint,
) -> jbyteArray {
    boundary(&mut env, |env| {
        let offset = usize::try_from(offset).map_err(|_| "Invalid compression offset")?;
        let length = usize::try_from(length).map_err(|_| "Invalid compression length")?;
        let limit =
            usize::try_from(output_limit).map_err(|_| "Invalid compression output limit")?;
        let input = env.convert_byte_array(input).map_err(|e| e.to_string())?;
        let end = offset
            .checked_add(length)
            .ok_or("Compression range overflow")?;
        if end > input.len() {
            return Err("Invalid compression input range".into());
        }
        let output =
            ysm_model_core::compressed::encode_standard(&input[offset..end], level, limit)?;
        Ok(env
            .byte_array_from_slice(&output)
            .map_err(|e| e.to_string())?
            .into_raw())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_elfmcys_yesstevemodel_client_nativecpu_NativeModelBridge_decompressModelBody(
    mut env: JNIEnv,
    _class: JClass,
    input: JByteArray,
    compression: jint,
    expected_length: jni::sys::jlong,
    decompressed_limit: jint,
) -> jbyteArray {
    boundary(&mut env, |env| {
        let limit =
            usize::try_from(decompressed_limit).map_err(|_| "Invalid decompression limit")?;
        let input = env.convert_byte_array(input).map_err(|e| e.to_string())?;
        let body = ysm_model_core::compressed::decode(&input, compression, expected_length, limit)?;
        Ok(env
            .byte_array_from_slice(&body)
            .map_err(|e| e.to_string())?
            .into_raw())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_elfmcys_yesstevemodel_client_nativecpu_NativeModelBridge_bakeGeometry(
    mut env: JNIEnv,
    _class: JClass,
    bones: JIntArray,
    cubes: JIntArray,
    faces: JFloatArray,
    flags: JByteArray,
    all: jboolean,
) -> jbyteArray {
    boundary(&mut env, |env| {
        let mut bs = vec![0; env.get_array_length(&bones).map_err(|e| e.to_string())? as usize];
        env.get_int_array_region(bones, 0, &mut bs)
            .map_err(|e| e.to_string())?;
        let mut cs = vec![0; env.get_array_length(&cubes).map_err(|e| e.to_string())? as usize];
        env.get_int_array_region(cubes, 0, &mut cs)
            .map_err(|e| e.to_string())?;
        let mut fs = vec![0.; env.get_array_length(&faces).map_err(|e| e.to_string())? as usize];
        env.get_float_array_region(faces, 0, &mut fs)
            .map_err(|e| e.to_string())?;
        let flags = env.convert_byte_array(flags).map_err(|e| e.to_string())?;
        let output = ysm_model_core::bake::cull(&bs, &cs, &fs, &flags, all != 0)?;
        Ok(env
            .byte_array_from_slice(&output)
            .map_err(|e| e.to_string())?
            .into_raw())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_elfmcys_yesstevemodel_client_nativecpu_NativeModelBridge_parseGeometry(
    mut env: JNIEnv,
    _class: JClass,
    input: JByteArray,
    model_type: jint,
    limit: jint,
) -> jbyteArray {
    boundary(&mut env, |env| {
        let bytes = env.convert_byte_array(input).map_err(|e| e.to_string())?;
        // Java's existing reader decides whether a rejected shape or coercion is valid.
        // Encoding/budget failures below must still propagate without a parser retry.
        let geo = ysm_model_core::geometry::parse_json(&bytes, model_type)
            .map_err(|e| format!("Invalid geometry JSON: {e}"))?;
        let output = ysm_model_core::geometry::encode(
            &geo,
            usize::try_from(limit).map_err(|_| "Invalid output limit")?,
        )?;
        Ok(env
            .byte_array_from_slice(&output)
            .map_err(|e| e.to_string())?
            .into_raw())
    })
}

fn boundary<T: Default>(env: &mut JNIEnv, f: impl FnOnce(&mut JNIEnv) -> Result<T, String>) -> T {
    match catch_unwind(AssertUnwindSafe(|| f(env))) {
        Ok(Ok(result)) => result,
        Ok(Err(error)) => {
            // A Java admission callback may have thrown cancellation or another
            // original exception. Preserve it while Rust locals unwind normally.
            if env.exception_check().unwrap_or(true) {
                return T::default();
            }
            let class = if error == "Native model output exceeds loading budget" {
                "com/elfmcys/yesstevemodel/client/nativecpu/NativeModelBudgetException"
            } else if error.starts_with("Unsupported model format:") {
                "java/lang/UnsupportedOperationException"
            } else {
                "java/lang/IllegalArgumentException"
            };
            let _ = env.throw_new(class, error);
            T::default()
        }
        Err(_) => {
            let _ = env.throw_new(
                "java/lang/IllegalStateException",
                "Rust model computation panicked",
            );
            T::default()
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_com_elfmcys_yesstevemodel_client_nativecpu_NativeModelBridge_abiVersion(
    _env: JNIEnv,
    _class: JClass,
) -> jint {
    8
}

#[no_mangle]
pub extern "system" fn Java_com_elfmcys_yesstevemodel_client_nativecpu_NativeModelBridge_decodeWebpRgbaInto(
    mut env: JNIEnv,
    _class: JClass,
    input: JByteArray,
    output: JByteBuffer,
    expected_width: jint,
    expected_height: jint,
) -> jboolean {
    boundary(&mut env, |env| {
        let input = env
            .convert_byte_array(input)
            .map_err(|error| error.to_string())?;
        let width = usize::try_from(expected_width).map_err(|_| "Invalid WebP width")?;
        let height = usize::try_from(expected_height).map_err(|_| "Invalid WebP height")?;
        let output_len = width
            .checked_mul(height)
            .and_then(|pixels| pixels.checked_mul(4))
            .ok_or("WebP output size overflow")?;
        let output_ptr = env
            .get_direct_buffer_address(&output)
            .map_err(|error| error.to_string())?;
        let output_capacity = env
            .get_direct_buffer_capacity(&output)
            .map_err(|error| error.to_string())?;
        if output_len > output_capacity {
            return Err("WebP output buffer is too small".into());
        }
        let mut features: libwebp_sys::WebPBitstreamFeatures = unsafe { std::mem::zeroed() };
        let status =
            unsafe { libwebp_sys::WebPGetFeatures(input.as_ptr(), input.len(), &mut features) };
        if status != libwebp_sys::VP8StatusCode::VP8_STATUS_OK {
            return Err("Invalid WebP image".into());
        }
        if features.has_animation == 1 {
            return Err("Animated WebP uses the ImageIO fallback".into());
        }
        if features.width != expected_width || features.height != expected_height {
            return Err("Invalid WebP dimensions".into());
        }
        let decoded = unsafe {
            libwebp_sys::WebPDecodeRGBAInto(
                input.as_ptr(),
                input.len(),
                output_ptr,
                output_len,
                expected_width
                    .checked_mul(4)
                    .ok_or("WebP row size overflow")?,
            )
        };
        if decoded.is_null() {
            return Err("Could not decode WebP image".into());
        }
        Ok(1)
    })
}

#[no_mangle]
pub extern "system" fn Java_com_elfmcys_yesstevemodel_client_nativecpu_NativeModelBridge_copyMesh(
    mut env: JNIEnv,
    _class: JClass,
    output: JByteBuffer,
    start: jint,
    capacity: jint,
    vertices: JFloatArray,
    lights: JIntArray,
    cullable: JBooleanArray,
) {
    boundary(&mut env, |env| {
        let start = usize::try_from(start).map_err(|_| "Invalid native snapshot offset")?;
        let capacity = usize::try_from(capacity).map_err(|_| "Invalid native snapshot capacity")?;
        let count = env.get_array_length(&lights).map_err(|e| e.to_string())? as usize;
        let floats = env.get_array_length(&vertices).map_err(|e| e.to_string())? as usize;
        let quads = env.get_array_length(&cullable).map_err(|e| e.to_string())? as usize;
        if count > capacity || !count.is_multiple_of(4) || floats != count * 8 || quads != count / 4
        {
            return Err("Invalid native snapshot arrays".into());
        }
        let ptr = env
            .get_direct_buffer_address(&output)
            .map_err(|e| e.to_string())?;
        let len = env
            .get_direct_buffer_capacity(&output)
            .map_err(|e| e.to_string())?;
        let lights_start = start
            .checked_add(
                capacity
                    .checked_mul(32)
                    .ok_or("Native snapshot too large")?,
            )
            .ok_or("Native snapshot too large")?;
        let culling_start = start
            .checked_add(
                capacity
                    .checked_mul(36)
                    .ok_or("Native snapshot too large")?,
            )
            .ok_or("Native snapshot too large")?;
        if start.checked_add(floats * 4).is_none_or(|end| end > len)
            || lights_start
                .checked_add(count * 4)
                .is_none_or(|end| end > len)
            || culling_start.checked_add(quads).is_none_or(|end| end > len)
        {
            return Err("Invalid native snapshot buffer length".into());
        }
        if count == 0 {
            return Ok(());
        }
        // Each array is pinned only for a memory copy. No JNI calls, allocation or
        // mesh calculations occur while a critical guard is held. Byte copies also
        // preserve float bit patterns from unaligned little-endian x86-64 buffers.
        let bytes = unsafe { std::slice::from_raw_parts(ptr, len) };
        {
            let target =
                unsafe { env.get_array_elements_critical(&vertices, ReleaseMode::CopyBack) }
                    .map_err(|e| e.to_string())?;
            unsafe {
                std::ptr::copy_nonoverlapping(
                    ptr.add(start),
                    target.as_ptr().cast::<u8>(),
                    floats * 4,
                )
            };
        }
        {
            let target = unsafe { env.get_array_elements_critical(&lights, ReleaseMode::CopyBack) }
                .map_err(|e| e.to_string())?;
            unsafe {
                std::ptr::copy_nonoverlapping(
                    ptr.add(lights_start),
                    target.as_ptr().cast::<u8>(),
                    count * 4,
                )
            };
        }
        {
            let mut target =
                unsafe { env.get_array_elements_critical(&cullable, ReleaseMode::CopyBack) }
                    .map_err(|e| e.to_string())?;
            for (destination, source) in target
                .iter_mut()
                .zip(&bytes[culling_start..culling_start + quads])
            {
                *destination = jboolean::from(*source != 0);
            }
        }
        Ok(())
    });
}

#[no_mangle]
pub extern "system" fn Java_com_elfmcys_yesstevemodel_client_nativecpu_NativeModelBridge_prepareMesh(
    mut env: JNIEnv,
    _class: JClass,
    geometry: JByteBuffer,
    input: JByteBuffer,
    output: JByteBuffer,
    part: jint,
    light: jint,
    full_bright: jint,
) -> jint {
    boundary(&mut env, |env| {
        let gp = env
            .get_direct_buffer_address(&geometry)
            .map_err(|e| e.to_string())?;
        let gl = env
            .get_direct_buffer_capacity(&geometry)
            .map_err(|e| e.to_string())?;
        let ip = env
            .get_direct_buffer_address(&input)
            .map_err(|e| e.to_string())?;
        let il = env
            .get_direct_buffer_capacity(&input)
            .map_err(|e| e.to_string())?;
        let op = env
            .get_direct_buffer_address(&output)
            .map_err(|e| e.to_string())?;
        let ol = env
            .get_direct_buffer_capacity(&output)
            .map_err(|e| e.to_string())?;
        let overlaps = |a: *mut u8, al: usize, b: *mut u8, bl: usize| {
            (a as usize) < (b as usize).saturating_add(bl)
                && (b as usize) < (a as usize).saturating_add(al)
        };
        if overlaps(gp, gl, op, ol) || overlaps(ip, il, op, ol) {
            return Err("Aliased native mesh buffers".into());
        }
        // Java owns all buffers and keeps them reachable until this synchronous call returns.
        let count = unsafe {
            ysm_model_core::mesh::prepare(
                std::slice::from_raw_parts(gp, gl),
                std::slice::from_raw_parts(ip, il),
                std::slice::from_raw_parts_mut(op, ol),
                part,
                light,
                full_bright,
            )?
        };
        Ok(count as jint)
    })
}
