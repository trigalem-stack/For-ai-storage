//! Примитивы сети: рамка, свёртка 3×3, полносвязный слой, ReLU, SE-блок.
//! Всё считается так же, как в `src/maia.js`: поле 8×8 растягивается в 10×10
//! с нулевой рамкой, отсчёт с индекса `c*100 + 11`.

use crate::maia::Layer;

/// Растянуть каналы 8×8 (`chans * 64`) в поле 10×10 (`chans * 100`) с рамкой.
pub fn pad(src: &[f32], chans: usize) -> Vec<f32> {
    let mut dst = vec![0.0f32; chans * 100];
    for c in 0..chans {
        let s = c * 64;
        let mut d = c * 100 + 11;
        for _r in 0..8 {
            for col in 0..8 {
                dst[d + col] = src[s + col];
            }
            d += 10;
        }
    }
    dst
}

/// Свёртка 3×3 по полю с рамкой: `nin` каналов → `oc` каналов.
pub fn conv3(px: &[f32], nin: usize, w: &[f32], bias: &[f32], oc: usize) -> Vec<f32> {
    let mut out = vec![0.0f32; oc * 64];
    for o in 0..oc {
        let woc = o * nin * 9;
        let bb = bias.get(o).copied().unwrap_or(0.0);
        let ob = o * 64;
        for r in 0..8 {
            let row_base = r * 10;
            for col in 0..8 {
                let p_base = row_base + col;
                let mut acc = bb;
                for i in 0..nin {
                    let wb = woc + i * 9;
                    let pb = i * 100 + p_base;
                    acc += w[wb] * px[pb] + w[wb + 1] * px[pb + 1] + w[wb + 2] * px[pb + 2]
                        + w[wb + 3] * px[pb + 10] + w[wb + 4] * px[pb + 11] + w[wb + 5] * px[pb + 12]
                        + w[wb + 6] * px[pb + 20] + w[wb + 7] * px[pb + 21] + w[wb + 8] * px[pb + 22];
                }
                out[ob + r * 8 + col] = acc;
            }
        }
    }
    out
}

/// Полносвязный слой: `n_in` → `nout`, плюс смещение.
pub fn fc(input: &[f32], n_in: usize, w: &[f32], bias: &[f32], nout: usize) -> Vec<f32> {
    let mut out = vec![0.0f32; nout];
    for o in 0..nout {
        let off = o * n_in;
        let mut acc = 0.0f32;
        for i in 0..n_in {
            acc += w[off + i] * input[i];
        }
        out[o] = acc + bias.get(o).copied().unwrap_or(0.0);
    }
    out
}

pub fn relu(a: &mut [f32]) {
    for v in a.iter_mut() {
        if *v < 0.0 {
            *v = 0.0;
        }
    }
}

/// Squeeze-and-Excitation для одного остаточного блока: возвращает
/// (масштаб канала, сдвиг канала) — по 64 значения.
pub fn se_block(
    c: &[f32],
    chans: usize,
    se1: &Layer,
    se2: &Layer,
) -> (Vec<f32>, Vec<f32>) {
    // среднее по 64 клеткам для каждого канала
    let mut avg = vec![0.0f32; chans];
    for ch in 0..chans {
        let mut s = 0.0f32;
        for q in 0..64 {
            s += c[ch * 64 + q];
        }
        avg[ch] = s / 64.0;
    }
    let mut h = fc(&avg, chans, &se1.weights_f32(), &se1.b, se1.nout as usize);
    relu(&mut h);
    let o = fc(&h, se1.nout as usize, &se2.weights_f32(), &se2.b, se2.nout as usize);
    let mut scale = vec![0.0f32; chans];
    let mut add = vec![0.0f32; chans];
    for ch in 0..chans {
        scale[ch] = 1.0 / (1.0 + (-o[ch]).exp());
        add[ch] = o.get(chans + ch).copied().unwrap_or(0.0);
    }
    (scale, add)
}

/// Полный проход сети: плоскости позиции → логиты политики (1858) и W/D/L.
/// Архитектура: inputconv → 6 блоков (conv1-RelU-conv2-SE-остаток) → головы.
pub fn forward(m: &crate::maia::Model, planes: &[f32]) -> (Vec<f32>, Vec<f32>) {
    let chans = m.channels as usize;
    let xp = pad(planes, m.planes);
    let mut a = conv3(&xp, m.planes, &m.inputconv.weights_f32(), &m.inputconv.b, m.inputconv.oc as usize);
    relu(&mut a);

    for blk in 0..m.blocks as usize {
        let conv1 = &m.block_conv1[blk];
        let conv2 = &m.block_conv2[blk];
        let bp = pad(&a, chans);
        let mut b = conv3(&bp, chans, &conv1.weights_f32(), &conv1.b, conv1.oc as usize);
        relu(&mut b);
        let bp2 = pad(&b, chans);
        let c = conv3(&bp2, chans, &conv2.weights_f32(), &conv2.b, conv2.oc as usize);
        let (scale, add) = m.se(blk, &c, chans);
        for ch in 0..chans {
            let base = ch * 64;
            for sq in 0..64 {
                let v = c[base + sq] * scale[ch] + add[ch] + a[base + sq];
                a[base + sq] = if v > 0.0 { v } else { 0.0 };
            }
        }
    }

    let ap = pad(&a, chans);
    let mut b = conv3(&ap, chans, &m.policy_conv1.weights_f32(), &m.policy_conv1.b, m.policy_conv1.oc as usize);
    relu(&mut b);
    let bp = pad(&b, chans);
    let policy = conv3(&bp, chans, &m.policy_conv2.weights_f32(), &m.policy_conv2.b, m.policy_conv2.oc as usize);

    let mut v = conv3(&ap, chans, &m.value_conv.weights_f32(), &m.value_conv.b, m.value_conv.oc as usize);
    relu(&mut v);
    let mut f = fc(&v, v.len(), &m.value_fc1.weights_f32(), &m.value_fc1.b, m.value_fc1.nout as usize);
    relu(&mut f);
    let logits3 = fc(&f, f.len(), &m.value_fc2.weights_f32(), &m.value_fc2.b, m.value_fc2.nout as usize);
    let mut wdl = logits3.clone();
    let mx = wdl.iter().cloned().fold(f32::NEG_INFINITY, f32::max);
    let mut sum = 0.0f32;
    for x in wdl.iter_mut() {
        *x = (*x - mx).exp();
        sum += *x;
    }
    for x in wdl.iter_mut() {
        *x /= sum;
    }
    (policy, wdl)
}

/// Пакетный проход по нескольким позициям в 4 потока.
///
/// Сеть считает одну позицию за раз, поэтому распараллеливаем именно пакет:
/// каждый поток берёт свою позицию из общего списка. Возвращает результаты в
/// том же порядке, что и вход (важно: интерфейс сопоставляет их с ходами).
pub fn forward_batch(
    m: &crate::maia::Model,
    batch: &[Vec<f32>],
    threads: usize,
) -> Vec<(Vec<f32>, Vec<f32>)> {
    let n = batch.len();
    if n == 0 {
        return Vec::new();
    }
    let workers = threads.max(1).min(n);
    if workers == 1 {
        return batch.iter().map(|p| forward(m, p)).collect();
    }
    let chunk = (n + workers - 1) / workers;
    let mut out: Vec<(Vec<f32>, Vec<f32>)> = Vec::with_capacity(n);
    std::thread::scope(|s| {
        let mut handles = Vec::new();
        for part in batch.chunks(chunk) {
            handles.push(s.spawn(move || part.iter().map(|p| forward(m, p)).collect::<Vec<_>>()));
        }
        for h in handles {
            out.extend(h.join().expect("поток сети упал"));
        }
    });
    out
}
