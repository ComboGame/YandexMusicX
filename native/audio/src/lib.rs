use jni::{
    objects::{JByteBuffer, JObject},
    JNIEnv,
};

// Stage 00: inspect whole stereo PCM16 frames without changing the caller's data.
fn inspect(pcm: &[u8]) -> i32 {
    if pcm.len() % 4 != 0 {
        return -1;
    }
    pcm.chunks_exact(2)
        .map(|pair| i32::from(i16::from_le_bytes([pair[0], pair[1]])).abs())
        .max()
        .unwrap_or(0)
}

#[no_mangle]
pub extern "system" fn Java_ru_combogame_yamusicx_playback_AudioBridge_version(
    _: JNIEnv,
    _: JObject,
) -> i32 {
    1
}

#[no_mangle]
pub extern "system" fn Java_ru_combogame_yamusicx_playback_AudioBridge_probe(
    env: JNIEnv,
    _: JObject,
    buffer: JByteBuffer,
    length: i32,
) -> i32 {
    let Ok(capacity) = env.get_direct_buffer_capacity(&buffer) else {
        return -1;
    };
    let Ok(size) = usize::try_from(length) else {
        return -1;
    };
    if size > capacity || size > 4096 {
        return -1;
    }
    if size == 0 {
        return 0;
    }
    let Ok(ptr) = env.get_direct_buffer_address(&buffer) else {
        return -1;
    };
    // SAFETY: the Java direct buffer stays locally referenced and exclusively
    // held by the synchronous caller. Only read the capacity-checked prefix.
    inspect(unsafe { std::slice::from_raw_parts(ptr, size) })
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn silence() {
        assert_eq!(inspect(&[0; 64]), 0);
    }
    #[test]
    fn empty() {
        assert_eq!(inspect(&[]), 0);
    }
    #[test]
    fn partial_frame() {
        assert_eq!(inspect(&[0; 2]), -1);
    }
    #[test]
    fn peak_in_second_channel() {
        assert_eq!(inspect(&[1, 0, 0, 128]), 32768);
    }
}
mod automix;
mod effects;
