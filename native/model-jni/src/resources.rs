use jni::{
    JNIEnv,
    objects::{JByteArray, JClass, JIntArray, JObjectArray, JString},
    sys::{jboolean, jbyteArray, jint},
};

#[no_mangle]
pub extern "system" fn Java_com_elfmcys_yesstevemodel_client_nativecpu_NativeResourcesBridge_parse(
    mut env: JNIEnv,
    _class: JClass,
    manifest: JByteArray,
    names: JObjectArray,
    data: JObjectArray,
    images: JIntArray,
    hash: JString,
    normalize: jboolean,
    limit: jint,
) -> jbyteArray {
    super::boundary(&mut env, |env| {
        let count = env.get_array_length(&names).map_err(|e| e.to_string())?;
        if env.get_array_length(&data).map_err(|e| e.to_string())? != count
            || env.get_array_length(&images).map_err(|e| e.to_string())?
                != count.checked_mul(3).ok_or("Too many resources")?
        {
            return Err("Invalid resource batch dimensions".into());
        }
        let manifest = env
            .convert_byte_array(manifest)
            .map_err(|e| e.to_string())?;
        let hash: String = env.get_string(&hash).map_err(|e| e.to_string())?.into();
        let mut image_info = vec![0; count as usize * 3];
        env.get_int_array_region(images, 0, &mut image_info)
            .map_err(|e| e.to_string())?;
        let mut resource_names = Vec::<String>::with_capacity(count as usize);
        let mut resource_data = Vec::with_capacity(count as usize);
        for index in 0..count {
            let name = JString::from(
                env.get_object_array_element(&names, index)
                    .map_err(|e| e.to_string())?,
            );
            resource_names.push(env.get_string(&name).map_err(|e| e.to_string())?.into());
            env.delete_local_ref(name).map_err(|e| e.to_string())?;
            let bytes = JByteArray::from(
                env.get_object_array_element(&data, index)
                    .map_err(|e| e.to_string())?,
            );
            resource_data.push(env.convert_byte_array(&bytes).map_err(|e| e.to_string())?);
            env.delete_local_ref(bytes).map_err(|e| e.to_string())?;
        }
        let resources: Vec<_> = resource_names
            .iter()
            .zip(&resource_data)
            .enumerate()
            .map(
                |(index, (name, data))| ysm_model_core::resources::Resource {
                    name,
                    data,
                    image: image_info[index * 3..index * 3 + 3].try_into().unwrap(),
                },
            )
            .collect();
        let output = match ysm_model_core::resources::parse_for_loading(
            &manifest,
            &resources,
            &hash,
            normalize != 0,
            usize::try_from(limit).map_err(|_| "Invalid resource output limit")?,
        ) {
            Ok(output) => output,
            Err(error) if !error.contains("loading budget") => {
                // Java validates rejected JSON through its existing reader, including Gson extensions.
                env.throw_new("java/lang/UnsupportedOperationException", error)
                    .map_err(|e| e.to_string())?;
                return Ok(std::ptr::null_mut());
            }
            Err(error) => return Err(error),
        };
        Ok(env
            .byte_array_from_slice(&output)
            .map_err(|e| e.to_string())?
            .into_raw())
    })
}
