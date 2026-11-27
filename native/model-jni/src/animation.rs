use jni::{
    JNIEnv,
    objects::{JByteArray, JClass, JString},
    sys::{jboolean, jbyteArray, jint},
};

#[no_mangle]
pub extern "system" fn Java_com_elfmcys_yesstevemodel_client_nativecpu_NativeAnimationBridge_parse(
    mut env: JNIEnv,
    _class: JClass,
    input: JByteArray,
    kind: jint,
    hash: JString,
    limit: jint,
) -> jbyteArray {
    super::boundary(&mut env, |env| {
        let bytes = env.convert_byte_array(input).map_err(|e| e.to_string())?;
        let hash: String = env.get_string(&hash).map_err(|e| e.to_string())?.into();
        let file = ysm_model_core::animation::parse_json(&bytes, kind, hash)
            .map_err(|e| format!("Invalid animation JSON: {e}"))?;
        let output = ysm_model_core::animation::encode_transfer(
            &file,
            usize::try_from(limit).map_err(|_| "Invalid output limit")?,
        )?;
        Ok(env
            .byte_array_from_slice(&output)
            .map_err(|e| e.to_string())?
            .into_raw())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_elfmcys_yesstevemodel_client_nativecpu_NativeAnimationBridge_prepare(
    mut env: JNIEnv,
    _class: JClass,
    input: JByteArray,
    normalize: jboolean,
    limit: jint,
) -> jbyteArray {
    super::boundary(&mut env, |env| {
        let bytes = env.convert_byte_array(input).map_err(|e| e.to_string())?;
        let mut reader = ysm_model_core::wire::Reader::new(&bytes);
        let mut file = ysm_model_core::animation::read_raw(&mut reader)?;
        if reader.at != bytes.len() {
            return Err("Trailing animation transfer data".into());
        }
        if normalize != 0 {
            ysm_model_core::animation::normalize_for_cache(&mut file);
        }
        let limit = usize::try_from(limit).map_err(|_| "Invalid output limit")?;
        let mut writer = ysm_model_core::wire::Writer::new(limit);
        if normalize != 0 {
            ysm_model_core::animation::write_raw(&mut writer, &file)?;
        }
        ysm_model_core::animation::write_prepared(&mut writer, &file)?;
        Ok(env
            .byte_array_from_slice(&writer.bytes)
            .map_err(|e| e.to_string())?
            .into_raw())
    })
}
