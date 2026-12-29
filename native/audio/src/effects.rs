use jni::{
    objects::{JByteBuffer, JObject},
    JNIEnv,
};
use std::f64::consts::TAU;

const HZ: [f64; 5] = [80., 250., 1000., 4000., 12000.];
// 25 normalized biquad coefficients, 20 channel histories, gain, init flag, five meters.
type State = [f64; 52];

fn coefficients(hz: f64, db: f64, rate: f64) -> [f64; 5] {
    if hz >= rate * 0.48 {
        return [1., 0., 0., 0., 0.];
    }
    let a = 10f64.powf(db / 40.);
    let w = TAU * hz / rate;
    let alpha = w.sin() / 2.;
    let d = 1. + alpha / a;
    [
        (1. + alpha * a) / d,
        -2. * w.cos() / d,
        (1. - alpha * a) / d,
        -2. * w.cos() / d,
        (1. - alpha / a) / d,
    ]
}

fn process<const FLOAT: bool>(data: &mut [u8], s: &mut State, rate: usize, ch: usize, settings: i64, meter: bool) {
    let db = |i: usize| ((settings >> (8 * i)) as i8).clamp(-12, 12) as f64;
    let gain = 10f64.powf(db(0) / 20.);
    let target = std::array::from_fn::<_, 5, _>(|i| coefficients(HZ[i], db(i + 1), rate as f64));
    let smooth = 1. - (-1. / (0.008 * rate as f64)).exp();
    if s[46] == 0. {
        for (i, c) in target.iter().enumerate() {
            s[i * 5..i * 5 + 5].copy_from_slice(c);
        }
        s[45] = gain;
        s[46] = 1.;
    }
    let mut goertzel = [[0.; 2]; 5];
    let cos = if meter {
        HZ.map(|f| 2. * (TAU * f / rate as f64).cos())
    } else {
        [0.; 5]
    };
    if settings == 0 {
        s[..47].fill(0.);
    }
    let width = if FLOAT { 4 } else { 2 };
    for frame in data.chunks_exact_mut(width * ch) {
        if settings != 0 {
            s[45] += smooth * (gain - s[45]);
            for (i, band) in target.iter().enumerate() {
                for (j, &v) in band.iter().enumerate() {
                    let k = 5 * i + j;
                    s[k] += smooth * (v - s[k]);
                }
            }
        }
        let mut mono = 0.;
        for (channel, p) in frame.chunks_exact_mut(width).enumerate() {
            let mut x = if FLOAT {
                f32::from_le_bytes([p[0],p[1],p[2],p[3]]) as f64
            } else { i16::from_le_bytes([p[0], p[1]]) as f64 / 32768. };
            if !x.is_finite() { x = 0.; }
            if settings != 0 {
                x *= s[45];
                for i in 0..5 {
                    let k = i * 5;
                    let h = 25 + 4 * i + 2 * channel;
                    let y = s[k] * x + s[h];
                    s[h] = s[k + 1] * x - s[k + 3] * y + s[h + 1];
                    s[h + 1] = s[k + 2] * x - s[k + 4] * y;
                    x = y;
                }
                // Soft knee above -0.72 dBFS, no lookahead or added frames.
                if x.abs() > 0.92 {
                    let excess = x.abs() - 0.92;
                    x = x.signum() * (0.92 + 0.08 * excess / (0.08 + excess));
                }
                if FLOAT {
                    p.copy_from_slice(&(x as f32).to_le_bytes());
                } else {
                    p.copy_from_slice(&((x * 32768.).round() as i16).to_le_bytes());
                }
            }
            mono += x;
        }
        if meter {
            for i in 0..5 {
                let [a, b] = goertzel[i];
                goertzel[i] = [mono / ch as f64 + cos[i] * a - b, a];
            }
        }
    }
    if meter {
        for i in 0..5 {
            let [a, b] = goertzel[i];
            let power = (a * a + b * b - cos[i] * a * b).max(0.);
            s[47 + i] = if HZ[i] >= rate as f64 * 0.48 {
                0.
            } else {
                (2. * power.sqrt() / (data.len() / (width * ch)).max(1) as f64).min(1.)
            };
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_ru_combogame_yamusicx_playback_AudioBridge_effect(
    env: JNIEnv,
    _: JObject,
    pcm: JByteBuffer,
    state: JByteBuffer,
    len: i32,
    rate: i32,
    channels: i32,
    settings: i64,
    meter: u8,
    float: u8,
) -> u8 {
    if !(8000..=192000).contains(&rate)
        || !(1..=2).contains(&channels)
        || len <= 0
        || len % (channels * if float != 0 {4} else {2}) != 0
    {
        return 0;
    }
    let n = len as usize;
    if env.get_direct_buffer_capacity(&pcm).unwrap_or(0) < n
        || env.get_direct_buffer_capacity(&state).unwrap_or(0) < std::mem::size_of::<State>()
    {
        return 0;
    }
    let (Ok(p), Ok(h)) = (
        env.get_direct_buffer_address(&pcm),
        env.get_direct_buffer_address(&state),
    ) else {
        return 0;
    };
    // Both direct buffers belong to this processor and stay referenced for this synchronous call.
    // Copy state to avoid relying on Java buffer alignment.
    unsafe {
        let mut local = h.cast::<State>().read_unaligned();
        let run = if float != 0 {process::<true>} else {process::<false>};
        run(
            std::slice::from_raw_parts_mut(p, n),
            &mut local,
            rate as usize,
            channels as usize,
            settings,
            meter != 0,
        );
        h.cast::<State>().write_unaligned(local);
    }
    1
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn float_gain_preserves_sub_pcm16_samples() {
        let mut data = 0.000001f32.to_le_bytes();
        process::<true>(&mut data,&mut [0.;52],48000,1,6,false);
        assert!((f32::from_le_bytes(data)-0.00000199526).abs()<1e-10);
    }
    #[test]
    fn exact_bypass_and_silent_input() {
        let mut data: Vec<u8> = (0..=255).collect();
        let original = data.clone();
        let mut s = [0.; 52];
        process::<false>(&mut data, &mut s, 44100, 2, 0, true);
        assert_eq!(original, data);
        data.fill(0);
        process::<false>(&mut data, &mut s, 44100, 2, 0x0c0c0c0c0c0c, false);
        assert!(data.iter().all(|&b| b == 0));
    }
    #[test]
    fn gain_limit_stereo_and_smoothing() {
        let mut s = [0.; 52];
        for rate in [8000, 44100, 48000, 192000] {
            for db in [6, 12, 244, 6] {
                let mut data = [255, 127, 0, 0].repeat(4096);

                process::<false>(&mut data, &mut s, rate, 2, db * 0x010101010101, true);
                assert!(s.iter().all(|x| x.is_finite()));
                assert!(data.chunks_exact(4).all(|p| p[2..] == [0, 0]));
            }
        }
        let before = s[45];
        process::<false>(&mut [0; 4], &mut s, 192000, 2, 12, false);
        assert!(s[45] > before && s[45] - before < 0.005);
        let mut data = [255, 127, 0, 128].repeat(128);
        process::<false>(&mut data, &mut [0.; 52], 48000, 2, 12, false);
        assert!(data.chunks_exact(4).all(|x| x[1] == 127 && x[3] == 128));
    }
    #[test]
    fn center_band_and_meter() {
        let mut data = Vec::new();

        for i in 0..4800 {
            data.extend_from_slice(&(((TAU * i as f64 / 48.).sin() * 3200.) as i16).to_le_bytes());
        }
        let mut s = [0.; 52];
        process::<false>(&mut data, &mut s, 48000, 1, 6 << 24, true);
        assert!((0.18..0.21).contains(&s[49]));
        assert!(s[48] < 0.01 && s[50] < 0.01);
    }
}
