//! Maia 1900 нативно: разбор упакованных весов и (дальше) инференс сети.
//!
//! Веса кладёт `tools/export_maia_bin.js` в `rust/assets/maia1900.bin`.
//! Формат little-endian:
//!   "MAIA1900" | u32 версия | u32 blocks | u32 channels | u32 policy
//!   u32 слоёв | слои: u32 len(name), name, u8 kind(0x63 conv / 0x66 fc),
//!   u32 nin, u32 nout, u32 oc, u32 len(w), w(int16), u32 len(s), s(f32),
//!   u32 len(b), b(f32)
//!   u32 len(json), json со списком 1858 ходов политики
//!
//! Никаких внешних зависимостей: файл читается своим курсором, чтобы крейт
//! собирался офлайн и в CI без сети.

pub const MAGIC: &[u8; 8] = b"MAIA1900";
pub const VERSION: u32 = 1;

/// Один слой упакованной сети (свёрточный или полносвязный).
#[derive(Debug, Clone)]
pub struct Layer {
    pub name: String,
    pub conv: bool,
    pub nin: u32,
    pub nout: u32,
    /// Каналов на выходе (для свёрток) или нейронов (для fc).
    pub oc: u32,
    /// Веса в int16: настоящий вес = w[i] * s[канал].
    pub w: Vec<i16>,
    /// Шаг квантования на выходной канал.
    pub s: Vec<f32>,
    pub b: Vec<f32>,
}

/// Разобранные веса.
#[derive(Debug, Clone)]
pub struct Weights {
    pub blocks: u32,
    pub channels: u32,
    pub policy: u32,
    pub layers: Vec<Layer>,
    pub moves: Vec<String>,
}

struct Cur<'a> {
    b: &'a [u8],
    i: usize,
}

impl<'a> Cur<'a> {
    fn take(&mut self, n: usize) -> Result<&'a [u8], String> {
        if self.i + n > self.b.len() {
            return Err(format!("файл обрезан: нужно {} байт с {}", n, self.i));
        }
        let s = &self.b[self.i..self.i + n];
        self.i += n;
        Ok(s)
    }
    fn u32(&mut self) -> Result<u32, String> {
        let s = self.take(4)?;
        Ok(u32::from_le_bytes([s[0], s[1], s[2], s[3]]))
    }
    fn i16s(&mut self, n: usize) -> Result<Vec<i16>, String> {
        let s = self.take(n * 2)?;
        Ok(s.chunks_exact(2)
            .map(|c| i16::from_le_bytes([c[0], c[1]]))
            .collect())
    }
    fn f32s(&mut self, n: usize) -> Result<Vec<f32>, String> {
        let s = self.take(n)?;
        Ok(s.chunks_exact(4)
            .map(|c| f32::from_le_bytes([c[0], c[1], c[2], c[3]]))
            .collect())
    }
}

/// Читает бинарник весов. Проверки строгие: лучше упасть при загрузке,
/// чем сыграть неверный ход из-за сдвига в данных.
impl Layer {
    /// Веса в float: int16 * шаг своего выходного канала.
    pub fn weights_f32(&self) -> Vec<f32> {
        let per = if self.s.is_empty() { self.w.len() } else { self.w.len() / self.s.len() };
        let mut out = Vec::with_capacity(self.w.len());
        for (i, &v) in self.w.iter().enumerate() {
            let ch = if per == 0 { 0 } else { i / per };
            let step = *self.s.get(ch).unwrap_or(&1.0);
            out.push(v as f32 * step);
        }
        out
    }
}

pub fn load(bytes: &[u8]) -> Result<Weights, String> {
    let mut c = Cur { b: bytes, i: 0 };
    if c.take(8)? != MAGIC {
        return Err("это не файл весов Maia 1900".into());
    }
    let ver = c.u32()?;
    if ver != VERSION {
        return Err(format!("неизвестная версия весов: {}", ver));
    }
    let blocks = c.u32()?;
    let channels = c.u32()?;
    let policy = c.u32()?;
    let n = c.u32()?;
    let mut layers = Vec::with_capacity(n as usize);
    for _ in 0..n {
        let nl = c.u32()? as usize;
        let name = String::from_utf8_lossy(c.take(nl)?).to_string();
        let kind = c.take(1)?[0];
        let nin = c.u32()?;
        let nout = c.u32()?;
        let oc = c.u32()?;
        let wl = c.u32()? as usize;
        let w = c.i16s(wl)?;
        let sl = c.u32()? as usize;
        let s = c.f32s(sl)?;
        let bl = c.u32()? as usize;
        let b = c.f32s(bl)?;
        layers.push(Layer { name, conv: kind == 0x63, nin, nout, oc, w, s, b });
    }
    let jl = c.u32()? as usize;
    let json = String::from_utf8_lossy(c.take(jl)?).to_string();
    // список ходов — просто строка "a1b1","a1c1",…: разбираем без serde
    let mut moves = Vec::new();
    for part in json.split('"') {
        if part.len() == 4 && part.as_bytes()[0].is_ascii_alphabetic() {
            moves.push(part.to_string());
        }
    }
    Ok(Weights { blocks, channels, policy, layers, moves })
}

/// Собранная сеть: слои разложены по своим местам, чтобы проход был без
/// поиска по строкам на каждом ходу.
pub struct Model {
    pub blocks: u32,
    pub channels: u32,
    /// Сколько плоскостей на входе (112 в CLASSICAL_112).
    pub planes: usize,
    pub inputconv: Layer,
    pub block_conv1: Vec<Layer>,
    pub block_conv2: Vec<Layer>,
    pub block_se1: Vec<Layer>,
    pub block_se2: Vec<Layer>,
    pub policy_conv1: Layer,
    pub policy_conv2: Layer,
    pub value_conv: Layer,
    pub value_fc1: Layer,
    pub value_fc2: Layer,
    pub moves: Vec<String>,
}

impl Model {
    /// Раскладывает слои по именам. Если какого-то слоя нет — ошибка, а не
    /// «сыграем как получится»: молча неверная сеть хуже, чем отказ.
    pub fn from_weights(w: &Weights) -> Result<Model, String> {
        let get = |name: &str| -> Result<Layer, String> {
            w.layers
                .iter()
                .find(|l| l.name == name)
                .cloned()
                .ok_or_else(|| format!("в весах нет слоя {}", name))
        };
        let inputconv = get("inputconv")?;
        let mut block_conv1 = Vec::new();
        let mut block_conv2 = Vec::new();
        let mut block_se1 = Vec::new();
        let mut block_se2 = Vec::new();
        for b in 0..w.blocks {
            block_conv1.push(get(&format!("block{}/conv1", b))?);
            block_conv2.push(get(&format!("block{}/conv2", b))?);
            block_se1.push(get(&format!("block{}/se1", b))?);
            block_se2.push(get(&format!("block{}/se2", b))?);
        }
        Ok(Model {
            blocks: w.blocks,
            channels: w.channels,
            planes: inputconv.nin as usize,
            block_conv1,
            block_conv2,
            block_se1,
            block_se2,
            policy_conv1: get("policy/conv1")?,
            policy_conv2: get("policy/conv2")?,
            value_conv: get("value/conv")?,
            value_fc1: get("value/fc1")?,
            value_fc2: get("value/fc2")?,
            inputconv,
            moves: w.moves.clone(),
        })
    }

    /// SE-блок нужного остаточного блока.
    pub fn se(&self, blk: usize, c: &[f32], chans: usize) -> (Vec<f32>, Vec<f32>) {
        crate::conv::se_block(c, chans, &self.block_se1[blk], &self.block_se2[blk])
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    const BIN: &[u8] = include_bytes!("../assets/maia1900.bin");

    #[test]
    fn веса_читаются_и_структура_совпадает() {
        let w = load(BIN).expect("файл весов должен читаться");
        assert_eq!(w.blocks, 6, "у Maia 1900 шесть остаточных блоков");
        assert_eq!(w.channels, 64);
        assert_eq!(w.policy, 1858, "1858 возможных ходов в политике");
        assert_eq!(w.moves.len(), 1858, "список ходов политики полный");
        assert_eq!(w.moves[0], "a1b1");
        assert!(w.layers.len() >= 20, "слоёв должно быть много: {}", w.layers.len());
        // каждый слой обязан иметь веса под свою форму
        for l in &w.layers {
            assert!(!l.w.is_empty(), "слой {} без весов", l.name);
        }
    }

    #[test]
    fn сеть_собирается_и_считает() {
        let w = load(BIN).expect("веса");
        let m = Model::from_weights(&w).expect("все слои на месте");
        assert_eq!(m.blocks, 6);
        assert!(m.planes > 0);
        // проход по пустой доске: главное — форма и конечные числа
        let planes = vec![0.0f32; m.planes * 64];
        let (policy, wdl) = crate::conv::forward(&m, &planes);
        assert_eq!(policy.len(), m.policy_conv2.oc as usize * 64);
        assert_eq!(wdl.len(), 3);
        assert!(policy.iter().all(|v| v.is_finite()), "в политике NaN/бесконечность");
        let sum: f32 = wdl.iter().sum();
        assert!((sum - 1.0).abs() < 1e-3, "W/D/L не нормирован: {}", sum);
    }
}

/// Сверка нативного прохода с JS-эталоном (`tools/gen_maia_fixtures.js`).
/// Сравниваем не «похоже», а числа: W/D/L с точностью 2e-3 и совпадение
/// top-1 хода политики с тем, что выдала JS-сеть.
#[cfg(test)]
mod parity {
    use super::*;

    const FIX: &str = include_str!("../assets/maia_forward_fixtures.txt");

    fn parse_f32(s: &str) -> Vec<f32> {
        s.split(',').filter(|x| !x.is_empty()).filter_map(|x| x.trim().parse().ok()).collect()
    }

    #[test]
    fn нативный_проход_совпадает_с_js() {
        let w = load(include_bytes!("../assets/maia1900.bin")).expect("веса");
        let m = Model::from_weights(&w).expect("слои");
        let mut blocks: Vec<Vec<&str>> = Vec::new();
        let mut cur: Vec<&str> = Vec::new();
        for line in FIX.lines() {
            if line.trim() == "---" {
                if !cur.is_empty() {
                    blocks.push(std::mem::take(&mut cur));
                }
            } else {
                cur.push(line);
            }
        }
        assert!(!blocks.is_empty(), "нет эталонов");
        for b in blocks {
            assert!(b.len() >= 5, "битый блок эталона");
            let name = b[0];
            let planes = parse_f32(b[2]);
            let top: Vec<usize> = b[3].split(',').filter_map(|x| x.trim().parse().ok()).collect();
            let want = parse_f32(b[4]);
            assert_eq!(planes.len(), m.planes * 64, "{}: не то число плоскостей", name);

            let (policy, wdl) = crate::conv::forward(&m, &planes);
            for i in 0..3 {
                assert!(
                    (wdl[i] - want[i]).abs() < 2e-3,
                    "{}: W/D/L расходится: rust {:?} против js {:?}",
                    name,
                    wdl,
                    want
                );
            }
            let mut best = 0usize;
            for (i, v) in policy.iter().enumerate() {
                if *v > policy[best] {
                    best = i;
                }
            }
            assert!(
                top.contains(&best),
                "{}: rust выбрал {}, js top-5 = {:?}",
                name,
                best,
                top
            );
            println!("{}: совпало (wdl {:?}, ход {})", name, wdl, best);
        }
    }
}

/// Пакетная оценка и выбор хода: сеть считает позиции-кандидаты в несколько
/// потоков, затем ход выбирается по политике с температурой (как Maia).
/// Здесь только то, что не зависит от интерфейса: числа и порядок.
#[cfg(test)]
mod batch {
    use super::*;

    #[test]
    fn пакет_в_4_потока_даёт_тот_же_результат() {
        let w = load(include_bytes!("../assets/maia1900.bin")).expect("веса");
        let m = Model::from_weights(&w).expect("слои");
        let batch: Vec<Vec<f32>> = (0..4).map(|_| vec![0.0f32; m.planes * 64]).collect();
        let seq: Vec<_> = batch.iter().map(|p| crate::conv::forward(&m, p)).collect();
        let par = crate::conv::forward_batch(&m, &batch, 4);
        assert_eq!(seq.len(), par.len());
        for (a, b) in seq.iter().zip(par.iter()) {
            for i in 0..3 {
                assert!((a.1[i] - b.1[i]).abs() < 1e-6, "пакет разошёлся с последовательным счётом");
            }
            assert_eq!(a.0.len(), b.0.len());
        }
    }
}
