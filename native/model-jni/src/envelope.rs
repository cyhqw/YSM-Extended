use super::boundary;
use jni::{
    JNIEnv,
    objects::{JByteArray, JClass, JObject, JValue},
    sys::jobject,
};
use ysm_model_core::compressed::{self, YSM_ZSTD};

#[no_mangle]
pub extern "system" fn Java_com_elfmcys_yesstevemodel_client_nativecpu_NativeEnvelopeBridge_decryptAndParse(
    mut env: JNIEnv,
    _class: JClass,
    input: JByteArray,
    admission: JObject,
) -> jobject {
    boundary(&mut env, |env| {
        let input = env.convert_byte_array(input).map_err(|e| e.to_string())?;
        let decrypted = ysm_model_core::crypto::decrypt(&input)?;
        drop(input);
        let frame = decrypted.as_slice();
        let size = compressed::declared_size(frame, YSM_ZSTD)?;
        if size < 0 {
            return envelope_result(env, frame, true);
        }
        // The Java callback grows the caller's existing lease using the authenticated
        // declared size. No allocation for decompression/output precedes admission.
        // Frame ownership stays local, including Java exceptions and Rust panics.
        let output_limit = env
            .call_method(&admission, "applyAsLong", "(J)J", &[JValue::Long(size)])
            .and_then(|value| value.j())
            .map_err(|e| e.to_string())?;
        if output_limit == 0 {
            return Ok(std::ptr::null_mut());
        }
        let limit = usize::try_from(size).map_err(|_| "Invalid raw limit")?;
        let output_limit = usize::try_from(output_limit).map_err(|_| "Invalid output limit")?;
        let body = compressed::decode(frame, YSM_ZSTD, size, limit)?;
        let model = ysm_model_core::binary::parse(&body, 0, true, 1, true, output_limit)?;
        let output = model.encode_for_cache(output_limit)?;
        envelope_result(env, &output, false)
    })
}

fn envelope_result(env: &mut JNIEnv, bytes: &[u8], is_frame: bool) -> Result<jobject, String> {
    let bytes = env
        .byte_array_from_slice(bytes)
        .map_err(|e| e.to_string())?;
    let empty = JByteArray::default();
    let (model, frame) = if is_frame {
        (&empty, &bytes)
    } else {
        (&bytes, &empty)
    };
    env.new_object(
        "com/elfmcys/yesstevemodel/client/nativecpu/NativeEnvelopeBridge$Result",
        "([B[B)V",
        &[JValue::Object(model), JValue::Object(frame)],
    )
    .map(JObject::into_raw)
    .map_err(|e| e.to_string())
}
