use jni::{
    objects::{JDoubleArray, JObject},
    sys::jdoubleArray,
    JNIEnv,
};

// Input is mean square energy in 5 ms windows, never audio samples.
const STEP: f64 = 5.0;
const CONFIDENCE: f64 = 0.68;

fn rhythm(power: &[f64]) -> Option<[f64; 4]> {
    if !(800..=3200).contains(&power.len())
        || power
            .iter()
            .any(|v| !v.is_finite() || !(0.0..=1.0).contains(v))
    {
        return None;
    }
    let energy: Vec<_> = power.iter().map(|x| x.sqrt()).collect();
    let mut onset = vec![0.0; energy.len()];
    for (i, &v) in energy.iter().enumerate() {
        let baseline = if i < 4 {
            0.0
        } else {
            energy[i - 4..i].iter().sum::<f64>() / 4.0
        };
        onset[i] = (v - baseline - 0.001).max(0.0);
    }
    // Smooth by one bin to tolerate attacks straddling a window boundary.
    let mut flux = vec![0.0; onset.len()];
    for (i, w) in onset.windows(3).enumerate() {
        flux[i + 1] = w[0] + 2.0 * w[1] + w[2];
    }
    let norm = flux.iter().map(|x| x * x).sum::<f64>();
    if norm < 0.001 {
        return None;
    }
    let correlation = |lag: usize| {
        let dot = flux
            .iter()
            .zip(&flux[lag..])
            .map(|(a, b)| a * b)
            .sum::<f64>();
        dot / norm * flux.len() as f64 / (flux.len() - lag) as f64
    };
    let mut best = 0.0;
    let mut lag = 0;
    for k in 67..=171 {
        let score = correlation(k);
        if score > best + 0.015 {
            best = score;
            lag = k;
        }
    }
    if best < CONFIDENCE {
        return None;
    }
    let (a, b) = (correlation(lag - 1), correlation(lag + 1));
    let offset = if 2.0 * best > a + b {
        (0.5 * (b - a) / (2.0 * best - a - b)).clamp(-0.5, 0.5)
    } else {
        0.0
    };
    let period = lag as f64 + offset;
    let mut bins = vec![0.0; lag + 1];
    for (i, v) in flux.iter().enumerate() {
        bins[(i as f64 % period).round() as usize] += v * v;
    }
    let phase = bins.iter().enumerate().max_by(|a, b| a.1.total_cmp(b.1))?.0;
    let mut hits = 0;
    let mut t = phase as f64;
    while t < flux.len() as f64 {
        let i = t as usize;
        if flux[i.saturating_sub(3)..(i + 4).min(flux.len())]
            .iter()
            .any(|v| v * v > norm * 0.002)
        {
            hits += 1;
        }
        t += period;
    }
    if hits < 6 {
        return None;
    }
    let confidence = best.min(hits as f64 * period / flux.len() as f64).min(1.0);
    let mean = power.iter().sum::<f64>() / power.len() as f64;
    Some([period * STEP, phase as f64 * STEP, confidence, mean.sqrt()])
}

fn transition(pair: &[f64], duration: i32, requested: i32) -> Option<[f64; 5]> {
    if pair.len() != 9
        || !pair.iter().all(|v| v.is_finite())
        || !(1000..=12000).contains(&requested)
        || duration <= requested + 500
    {
        return None;
    }
    let (out, incoming) = (&pair[..4], &pair[4..8]);
    for beat in [out, incoming] {
        if !(330.0..=860.0).contains(&beat[0]) || beat[2] < CONFIDENCE || beat[3] < 0.001 {
            return None;
        }
    }
    let ratio = incoming[0] / out[0];
    if !(0.94..=1.06).contains(&ratio) {
        return None;
    }
    // Keep the entire intro. Delay its start to make the two beat grids coincide.
    let earliest = (duration - requested) as f64;
    let delay = (pair[8] + out[1] - incoming[1] / ratio - earliest).rem_euclid(out[0]);
    let start = earliest + delay;
    let length = duration as f64 - start;
    if length < 750.0 {
        return None;
    }
    Some([start, 0.0, length, ratio, out[0]])
}

#[no_mangle]
pub extern "system" fn Java_ru_combogame_yamusicx_playback_AudioBridge_automix(
    env: JNIEnv,
    _: JObject,
    input: JDoubleArray,
    duration: i32,
    requested: i32,
) -> jdoubleArray {
    let run = || {
        let n = env.get_array_length(&input).ok()? as usize;
        if n > 3200 {
            return None;
        }
        let mut values = vec![0.0; n];
        env.get_double_array_region(&input, 0, &mut values).ok()?;
        let result = if duration == 0 {
            rhythm(&values)?.to_vec()
        } else {
            transition(&values, duration, requested)?.to_vec()
        };
        let array = env.new_double_array(result.len() as i32).ok()?;
        env.set_double_array_region(&array, 0, &result).ok()?;
        Some(array.into_raw())
    };
    run().unwrap_or(std::ptr::null_mut())
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn clicks_and_phase() {
        for lag in [75, 96, 100, 104, 121, 150] {
            let mut x = vec![0.0; 2400];
            for i in (27..2400).step_by(lag) {
                x[i] = 0.1;
            }
            let beat = rhythm(&x).unwrap();
            assert!((beat[0] - lag as f64 * STEP).abs() < 1.0);
            assert!((beat[1] - 135.0).abs() <= 5.0);
            assert!(beat[2] >= CONFIDENCE);
        }
    }
    #[test]
    fn weak_or_short() {
        for x in [
            vec![0.0; 2000],
            vec![0.03; 2000],
            vec![0.2; 500],
            vec![f64::NAN; 2000],
        ] {
            assert!(rhythm(&x).is_none());
        }
    }
    #[test]
    fn align_without_cutting_and_reject_bad_pairs() {
        let mut p = [500., 40., 0.9, 0.1, 520., 104., 0.95, 0.2, 8000.];
        assert_eq!(
            transition(&p, 20000, 5000),
            Some([15440., 0., 4560., 1.04, 500.])
        );
        p[4] = 535.;
        assert!(transition(&p, 20000, 5000).is_none());
        p[4] = 500.;
        p[6] = 0.67;
        assert!(transition(&p, 20000, 5000).is_none());
    }
}
